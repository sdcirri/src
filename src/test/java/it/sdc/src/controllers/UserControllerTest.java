package it.sdc.src.controllers;

import it.sdc.src.auth.UserPrincipal;
import it.sdc.src.db.entities.UserSessionDB;
import it.sdc.src.service.UserService;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.stream.Stream;

import static it.sdc.src.test.fixtures.BearerAuthFixtures.mockPrincipal;
import static it.sdc.src.test.fixtures.BearerAuthFixtures.mockSession;
import static it.sdc.src.test.fixtures.S3Fixtures.GENERIC_S3_ERROR;
import static it.sdc.src.test.fixtures.UserFixtures.mockUserWithId;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class UserControllerTest {
    @Mock
    UserService userService;

    @Mock
    MultipartFile image;

    @Mock
    PasswordEncoder passwordEncoder;

    @InjectMocks
    UserController userController;

    private static Stream<Throwable> errors() {
        return Stream.of(
                new IOException("broken stream"),
                GENERIC_S3_ERROR
        );
    }

    @ParameterizedTest
    @MethodSource("errors")
    void setProPic_shouldHandleMemoryAndS3IOErrors(Throwable t) throws IOException {
        when(passwordEncoder.encode(any())).thenReturn("hash");
        UserSessionDB mockSession = mockSession(mockUserWithId(passwordEncoder, 1));
        UserPrincipal principal = mockPrincipal(mockSession);
        doThrow(t).when(userService).setProPic(any(), any());

        assertThatThrownBy(() -> userController.setProPic(principal, image))
                .isInstanceOf(RuntimeException.class)
                .hasMessage(UserController.PROPIC_IO_ERROR_MSG);
    }
}
