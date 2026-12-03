package org.srt.chess;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Collectors;

/**
 * A logged-in user for tests over real HTTP (ADR 0019): a {@link RestTestClient} that sends the session cookie and the
 * CSRF token with every request, as the browser and our frontend do.
 * <p>
 * {@link #sharedFor} signs up one user per Spring test context and hands it to every test of that context: each sign-up
 * costs about 100 ms of bcrypt on purpose, and most tests only need <em>a</em> logged-in user. {@link #opponentFor}
 * is a second one, the same way, for the other player of a friend game: one account can't take both seats (ADR 0020).
 * {@link #strangerFor} is a third, who plays none of the games and is invited to none. Tests that log out, or need
 * more users, take a fresh one with {@link #signUp}.
 *
 * @param client       sends the session cookie, the {@code XSRF-TOKEN} cookie and the {@code X-XSRF-TOKEN} header
 * @param username     the user's name
 * @param cookieHeader the same cookies as one {@code Cookie} header, for a WebSocket handshake
 */
public record LoggedInClient(RestTestClient client, String username, String cookieHeader) {

    public static final String PASSWORD = "test password";

    private static final String CSRF_COOKIE = "XSRF-TOKEN";

    /**
     * One user per test context; the context's {@link RestTestClient} is the key. Weak, so a context closed by the
     * test framework doesn't stay reachable from here.
     */
    private static final Map<RestTestClient, LoggedInClient> SHARED = Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<RestTestClient, LoggedInClient> OPPONENTS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<RestTestClient, LoggedInClient> STRANGERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Returns this test context's logged-in user, signing it up on first use.
     */
    public static LoggedInClient sharedFor(RestTestClient anonymousClient) {
        return SHARED.computeIfAbsent(anonymousClient, LoggedInClient::signUp);
    }

    /**
     * Returns this test context's second logged-in user, for joining the friend games that {@link #sharedFor}'s user
     * starts, signing it up on first use.
     */
    public static LoggedInClient opponentFor(RestTestClient anonymousClient) {
        return OPPONENTS.computeIfAbsent(anonymousClient, LoggedInClient::signUp);
    }

    /**
     * Returns this test context's third logged-in user, who plays none of the games and is invited to none, so may
     * neither see nor change them (ADR 0021), signing it up on first use.
     */
    public static LoggedInClient strangerFor(RestTestClient anonymousClient) {
        return STRANGERS.computeIfAbsent(anonymousClient, LoggedInClient::signUp);
    }

    /**
     * Signs up a new user with a random name, which logs it in.
     */
    public static LoggedInClient signUp(RestTestClient anonymousClient) {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 15);
        String csrfToken = csrfToken(anonymousClient);
        EntityExchangeResult<byte[]> signUp = anonymousClient.post().uri("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie(CSRF_COOKIE, csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", PASSWORD))
                .exchange()
                .expectStatus().isCreated()
                .expectBody().returnResult();
        return loggedIn(anonymousClient, username, signUp);
    }

    /**
     * Logs an existing user in, as {@code POST /api/session} does in the browser.
     */
    public static LoggedInClient logIn(RestTestClient anonymousClient, String username) {
        String csrfToken = csrfToken(anonymousClient);
        EntityExchangeResult<byte[]> logIn = anonymousClient.post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie(CSRF_COOKIE, csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", PASSWORD))
                .exchange()
                .expectStatus().isOk()
                .expectBody().returnResult();
        return loggedIn(anonymousClient, username, logIn);
    }

    /**
     * Returns a CSRF token the way the frontend gets one: from the cookie of its first request, here
     * {@code GET /api/session}.
     */
    public static String csrfToken(RestTestClient client) {
        return client.get().uri("/api/session")
                .exchange()
                .expectCookie().exists(CSRF_COOKIE)
                .returnResult()
                .getResponseCookies().getFirst(CSRF_COOKIE).getValue();
    }

    /**
     * Takes the session cookie and the new CSRF token from the answer that logged in, as the browser keeps both cookies
     * and the frontend reads the token's cookie before each request. The old token is done with: login replaces it.
     */
    private static LoggedInClient loggedIn(RestTestClient anonymousClient, String username,
            EntityExchangeResult<?> login) {
        ResponseCookie session = sessionCookie(login);
        // The answer first clears the old token's cookie, then sets the new one; the browser keeps the last.
        String csrfToken = login.getResponseCookies().get(CSRF_COOKIE).getLast().getValue();
        RestTestClient client = anonymousClient.mutate()
                .defaultCookie(session.getName(), session.getValue())
                .defaultCookie(CSRF_COOKIE, csrfToken)
                .defaultHeader("X-XSRF-TOKEN", csrfToken)
                .build();
        String cookieHeader = session.getName() + "=" + session.getValue() + "; " + CSRF_COOKIE + "=" + csrfToken;
        return new LoggedInClient(client, username, cookieHeader);
    }

    /**
     * The session cookie, whatever its name ({@code SESSION} from Spring Session): every cookie the login sets that
     * isn't the CSRF token's.
     */
    private static ResponseCookie sessionCookie(EntityExchangeResult<?> login) {
        Map<String, ResponseCookie> sessionCookies = login.getResponseCookies().entrySet().stream()
                .filter(cookies -> !cookies.getKey().equals(CSRF_COOKIE))
                .collect(Collectors.toMap(Map.Entry::getKey, cookies -> cookies.getValue().getLast()));
        if (sessionCookies.size() != 1) {
            throw new IllegalStateException("Expected one session cookie, got " + sessionCookies.keySet());
        }
        return Objects.requireNonNull(sessionCookies.values().iterator().next());
    }
}
