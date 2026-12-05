package org.srt.chess.user;

import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Logs in and out through {@code /api/session} over real HTTP, against a Testcontainers Postgres (ADR 0019).
 * <p>
 * Every test signs up a user of its own ({@link LoggedInClient#signUp}), because some of them log out.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class SessionApiTests {

    private static final String SESSION_COOKIE = "SESSION";

    @Autowired
    RestTestClient anonymousClient;

    @Test
    void signingUpLogsTheUserIn() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        user.client().get().uri("/api/session")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.username").isEqualTo(user.username())
                .jsonPath("$.id").exists();
    }

    @Test
    void logsInWithTheUsernameInAnyLetterCase() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        LoggedInClient user = LoggedInClient.logIn(anonymousClient, username.toUpperCase());

        user.client().get().uri("/api/session")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.username").isEqualTo(username);
    }

    @Test
    void answersALoginWithTheUserAndASessionCookie() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        logIn(username, LoggedInClient.PASSWORD)
                .expectStatus().isOk()
                .expectCookie().httpOnly(SESSION_COOKIE, true)
                .expectCookie().sameSite(SESSION_COOKIE, "Lax")
                .expectBody()
                .jsonPath("$.username").isEqualTo(username)
                .jsonPath("$.password").doesNotExist();
    }

    @Test
    void refusesAWrongPasswordAndAnUnknownUsernameAlike() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        List.of(logIn(username, "wrong password"), logIn("nobody_" + username.substring(0, 10), "wrong password"))
                .forEach(answer -> answer
                        .expectStatus().isUnauthorized()
                        .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .expectHeader().doesNotExist(HttpHeaders.LOCATION)
                        .expectBody()
                        .jsonPath("$.title").isEqualTo("Login failed")
                        .jsonPath("$.detail").isEqualTo("Wrong username or password."));
    }

    /**
     * bcrypt can't check more than 72 bytes. A longer password can't belong to anyone, so it is an ordinary wrong
     * login, not a server error.
     */
    @Test
    void refusesAPasswordLongerThanBcryptCanCheckAsAWrongLogin() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        logIn(username, "x".repeat(100)).expectStatus().isUnauthorized();
    }

    @Test
    void refusesALoginWithoutTheCsrfToken() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", username, "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void answersWhoIsLoggedInWith401WithoutLogin() {
        anonymousClient.get().uri("/api/session")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not logged in");
    }

    /**
     * Session fixation: an id that someone planted in the browser before the login must not become a logged-in
     * session. The login gives the session a new id, and the old one no longer works.
     */
    @Test
    void givesTheSessionANewIdOnLogin() {
        LoggedInClient before = LoggedInClient.signUp(anonymousClient);
        String oldSession = sessionId(before);

        // The logged-in client sends its session cookie and CSRF token, as a browser that logs in again would.
        EntityExchangeResult<byte[]> login = before.client().post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", before.username(), "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody().returnResult();

        ResponseCookie newSession = login.getResponseCookies().getFirst(SESSION_COOKIE);
        assertThat(newSession).isNotNull();
        assertThat(newSession.getValue()).isNotEqualTo(oldSession);
        anonymousClient.get().uri("/api/session")
                .cookie(SESSION_COOKIE, oldSession)
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void replacesTheCsrfTokenOnLogin() {
        String username = LoggedInClient.signUp(anonymousClient).username();
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);

        EntityExchangeResult<byte[]> login = anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody().returnResult();

        // The answer may first clear the old cookie; the last one is what the browser keeps.
        ResponseCookie newToken = login.getResponseCookies().get("XSRF-TOKEN").getLast();
        assertThat(newToken.getValue()).isNotBlank().isNotEqualTo(csrfToken);
    }

    /**
     * The frontend reads the cookie before each request. Right after logging in, the cookie that the login's answer
     * set must be enough for the next change, without another request in between.
     */
    @Test
    void acceptsTheNewCsrfTokenForTheNextChangeRightAfterLogin() {
        String username = LoggedInClient.signUp(anonymousClient).username();
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);

        EntityExchangeResult<byte[]> login = anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody().returnResult();
        String session = login.getResponseCookies().getFirst(SESSION_COOKIE).getValue();
        String newToken = login.getResponseCookies().get("XSRF-TOKEN").getLast().getValue();

        anonymousClient.post().uri("/api/games")
                .cookie(SESSION_COOKIE, session)
                .cookie("XSRF-TOKEN", newToken)
                .header("X-XSRF-TOKEN", newToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mode", "SOLO"))
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void logOutEndsTheSession() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        user.client().delete().uri("/api/session")
                .exchange()
                .expectStatus().isNoContent();

        user.client().get().uri("/api/session")
                .exchange()
                .expectStatus().isUnauthorized();
        user.client().post().uri("/api/games")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * After logging out, the frontend shows the login page, whose next request is the login: a {@code POST}. The
     * logout's answer must leave the browser a new CSRF token for it, as the login's answer does, without another
     * request in between.
     */
    @Test
    void acceptsTheNewCsrfTokenForALoginRightAfterLogOut() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        EntityExchangeResult<byte[]> logOut = user.client().delete().uri("/api/session")
                .exchange()
                .expectStatus().isNoContent()
                .expectBody().returnResult();

        // The answer may first clear the old cookie; the last one is what the browser keeps.
        ResponseCookie newToken = logOut.getResponseCookies().get("XSRF-TOKEN").getLast();
        assertThat(newToken.getValue()).isNotBlank().isNotEqualTo(csrfTokenOf(user));
        anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", newToken.getValue())
                .header("X-XSRF-TOKEN", newToken.getValue())
                .body(Map.of("username", user.username(), "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void refusesALogOutWithoutLogin() {
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);

        anonymousClient.delete().uri("/api/session")
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .exchange()
                .expectStatus().isUnauthorized();
    }

    private RestTestClient.ResponseSpec logIn(String username, String password) {
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);
        return anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", password))
                .exchange();
    }

    private static String sessionId(LoggedInClient user) {
        return user.cookieHeader().split(";")[0].substring((SESSION_COOKIE + "=").length());
    }

    private static String csrfTokenOf(LoggedInClient user) {
        return user.cookieHeader().split("; ")[1].substring("XSRF-TOKEN=".length());
    }
}
