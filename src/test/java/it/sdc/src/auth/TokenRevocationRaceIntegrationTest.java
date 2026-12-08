package it.sdc.src.auth;

import it.sdc.src.db.entities.UserDB;
import it.sdc.src.db.entities.UserSessionDB;
import it.sdc.src.db.repositories.UserDBRepository;
import it.sdc.src.db.repositories.UserSessionDBRepository;
import it.sdc.src.service.SessionService;
import it.sdc.src.test.BaseIntegrationTest;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.mockito.stubbing.Answer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;

import static it.sdc.src.test.fixtures.BearerAuthFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class TokenRevocationRaceIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private UserDBRepository userRepository;

    @Autowired
    private UserSessionDBRepository sessionRepository;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private RedisTemplate<String, UserPrincipal> redis;

    @Autowired
    private StringRedisTemplate revocations;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void revokedToken_shouldNotBeRecachedAfterConcurrentIntrospection(boolean refresh) throws Exception {
        UserDB user = userRepository.save(
                UserDB.builder()
                        .username("race-" + UUID.randomUUID())
                        .displayName("Race Test")
                        .passwordHash("unused")
                        .registrationTimeUTC(Instant.now())
                        .build()
        );

        UserSessionDB session = sessionRepository.save(mockSession(user));
        String token = refresh ? encodedPlainRefreshToken(session) : encodedPlainAccessToken(session);

        // 2. Synchronization barriers.
        CountDownLatch dbReadCompleted = new CountDownLatch(1), resumeIntrospection = new CountDownLatch(1);

        // 3. Wrap ONLY the repository used by this introspection.
        //    The underlying repository and database remain real.
        UserSessionDBRepository delayedRepository = mock(UserSessionDBRepository.class);

        Answer<Optional<UserSessionDB>> delayedLookup = invocation -> {
            byte[] tokenHash = invocation.getArgument(0);

            // Execute the actual PostgreSQL query.
            Optional<UserSessionDB> result = refresh
                    ? sessionRepository.findByRefreshToken(tokenHash)
                    : sessionRepository.findByAccessToken(tokenHash);

            // PostgreSQL has returned its result.
            dbReadCompleted.countDown();

            // Do not return it to the cache until revocation completes.
            if (!resumeIntrospection.await(10, TimeUnit.SECONDS))
                throw new AssertionError("Timed out waiting for session revocation");

            return result;
        };

        if (refresh)
            when(delayedRepository.findByRefreshToken(any(byte[].class))).thenAnswer(delayedLookup);
        else
            when(delayedRepository.findByAccessToken(any(byte[].class))).thenAnswer(delayedLookup);

        TokenIntrospectionCache testCache = new TokenIntrospectionCache(delayedRepository, redis, revocations);

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            // 4. Start introspection on a separate thread.
            Future<?> firstIntrospection = executor.submit(() -> {
                try {
                    introspect(testCache, refresh, token);
                } catch (BadOpaqueTokenException ignored) {
                    // A correct implementation may detect the revocation.
                }
            });

            // Wait until PostgreSQL has returned the session.
            boolean readCompleted = dbReadCompleted.await(10, TimeUnit.SECONDS);

            if (!readCompleted && firstIntrospection.isDone()) {
                // Expose an underlying exception instead of hiding it
                // behind a misleading latch timeout.
                firstIntrospection.get();
            }

            assertThat(readCompleted).as("First introspection must complete the DB read").isTrue();

            // 5. Revoke the session through the real application service.
            //    This call completes its PostgreSQL transaction.
            sessionService.invalidateSession(session.getId());

            assertThat(sessionRepository.existsById(session.getId()))
                    .as("Session must be deleted from PostgreSQL").isFalse();

            // 6. Let the original introspection finish.
            resumeIntrospection.countDown();
            firstIntrospection.get(10, TimeUnit.SECONDS);

            // 7. A new introspection must reject the revoked token.
            assertThatThrownBy(
                    () -> introspect(testCache, refresh, token)
            ).as("Revoked token must not be accepted").isInstanceOf(BadOpaqueTokenException.class);

        } finally {
            resumeIntrospection.countDown();
            executor.shutdownNow();
        }
    }

    private static void introspect(TokenIntrospectionCache cache, boolean refresh, String token) {
        if (refresh) cache.introspectRefreshToken(token);
        else cache.introspectAccessToken(token);
    }
}
