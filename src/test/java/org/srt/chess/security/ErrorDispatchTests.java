package org.srt.chess.security;

import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.user.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * An unhandled exception is forwarded to Spring Boot's {@code /error}, a second trip through the security filters.
 * For an open endpoint, called without login, that trip must not turn the 500 into a 401 and hide the real error.
 * <p>
 * The service is a mock that fails, since no real request makes the sign-up fail with a server error.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class ErrorDispatchTests {

    @Autowired
    RestTestClient anonymousClient;

    @MockitoBean
    UserService userService;

    @Test
    void keepsAServerErrorOnAnOpenEndpointA500WithoutLogin() {
        given(userService.signUp(anyString(), anyString())).willThrow(new IllegalStateException("a bug"));
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);

        anonymousClient.post().uri("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", "error_dispatch", "password", "a password"))
                .exchange()
                .expectStatus().is5xxServerError();
    }
}
