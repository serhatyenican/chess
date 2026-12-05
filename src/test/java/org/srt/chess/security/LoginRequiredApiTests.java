package org.srt.chess.security;

import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Map;
import java.util.UUID;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Everything but signing up and logging in needs login, and every change needs the CSRF token (ADR 0019).
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class LoginRequiredApiTests {

    @Autowired
    RestTestClient anonymousClient;

    @Test
    void answersAGameRequestWithoutLoginWith401NotARedirect() {
        anonymousClient.get().uri("/api/games/{id}", UUID.randomUUID())
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().doesNotExist(HttpHeaders.LOCATION)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not logged in")
                // The frontend relies on the type to tell an ended login from other 401 answers.
                .jsonPath("$.type").isEqualTo("/problems/not-logged-in");
    }

    @Test
    void refusesStartingAGameWithoutLoginEvenWithTheCsrfToken() {
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);

        anonymousClient.post().uri("/api/games")
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void letsALoggedInUserStartAGame() {
        LoggedInClient.sharedFor(anonymousClient).client().post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mode", "SOLO"))
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void refusesAChangeWithoutTheCsrfHeaderEvenWhenLoggedIn() {
        LoggedInClient user = LoggedInClient.sharedFor(anonymousClient);
        // Only the session cookie: what another site can make the browser send.
        String sessionCookie = user.cookieHeader().split(";")[0];

        anonymousClient.post().uri("/api/games")
                .header(HttpHeaders.COOKIE, sessionCookie)
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("CSRF token refused");
    }

    @Test
    void keepsTheOpenPagesOpen() {
        anonymousClient.get().uri("/actuator/health").exchange().expectStatus().isOk();
        anonymousClient.get().uri("/v3/api-docs").exchange().expectStatus().isOk();
        anonymousClient.get().uri("/swagger-ui/index.html").exchange().expectStatus().isOk();
    }
}
