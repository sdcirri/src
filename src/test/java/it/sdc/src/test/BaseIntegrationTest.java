package it.sdc.src.test;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.nio.file.Path;

public abstract class BaseIntegrationTest {
    private static final String GARAGE_ACCESS_KEY = "GK" + "0123456789ab".repeat(2);
    private static final String GARAGE_SECRET_KEY = "0123456789abcdef".repeat(4);

    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.1");

    static final GenericContainer<?> redis = new GenericContainer<>(
            DockerImageName.parse("redis:8-alpine")
    ).withExposedPorts(6379);

    static final GenericContainer<?> garage = new GenericContainer<>(
            DockerImageName.parse("dxflrs/garage:v2.6.0")
    )
            .withCopyFileToContainer(
                    MountableFile.forHostPath(Path.of("conf/garage/garage.toml").toAbsolutePath()),
                    "/etc/garage.toml"
            )
            .withEnv("GARAGE_RPC_SECRET", "fedcba9876543210".repeat(4))
            .withEnv("GARAGE_DEFAULT_ACCESS_KEY", GARAGE_ACCESS_KEY)
            .withEnv("GARAGE_DEFAULT_SECRET_KEY", GARAGE_SECRET_KEY)
            .withEnv("GARAGE_DEFAULT_BUCKET", "src-avatars")
            .withExposedPorts(3900, 3903)
            .withCommand("/garage", "server", "--single-node", "--default-bucket")
            .waitingFor(Wait.forHttp("/health").forPort(3903).forStatusCode(200));

    static {
        System.setProperty("aws.accessKeyId", GARAGE_ACCESS_KEY);
        System.setProperty("aws.secretAccessKey", GARAGE_SECRET_KEY);

        postgres.start();
        redis.start();
        garage.start();
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));

        registry.add("storage.s3.endpoint", () ->
                "http://" + garage.getHost() + ":" + garage.getMappedPort(3900));
        registry.add("storage.s3.avatar-bucket", () -> "src-avatars");
    }

    @AfterEach
    protected void cleanup() {
        try {
            jdbcTemplate.execute("""
            TRUNCATE TABLE
                src_messages,
                src_chats,
                src_sessions,
                src_users_crypto,
                src_users
            RESTART IDENTITY CASCADE
            """);
        } finally {
            try (var connection = redisConnectionFactory.getConnection()) {
                connection.serverCommands().flushDb();
            }
        }
    }
}
