package org.srt.chess.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Signs up through {@code POST /api/users} over real HTTP, against a Testcontainers Postgres (ADR 0019).
 * <p>
 * Like a browser, each test first makes a request that hands out the CSRF token in the {@code XSRF-TOKEN} cookie, and
 * sends it back as cookie and {@code X-XSRF-TOKEN} header. The database is shared by all tests, so every test signs up
 * with a username of its own.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class SignUpApiTests {

    private static final String PASSWORD = "correct horse";

    @Autowired
    RestTestClient client;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    PasswordEncoder passwordEncoder;

    String csrfToken;

    @BeforeEach
    void fetchCsrfToken() {
        ResponseCookie cookie = client.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectCookie().exists("XSRF-TOKEN")
                .expectCookie().httpOnly("XSRF-TOKEN", false)
                .returnResult()
                .getResponseCookies().getFirst("XSRF-TOKEN");
        csrfToken = cookie.getValue();
    }

    @Test
    void createsTheAccount() {
        String username = uniqueUsername("New_");

        UserResponse user = signUp(username, PASSWORD)
                .expectStatus().isCreated()
                .expectBody(UserResponse.class)
                .returnResult().getResponseBody();

        assertThat(user.id()).isNotNull();
        assertThat(user.username()).isEqualTo(username);
    }

    @Test
    void storesOnlyABcryptHashOfThePassword() {
        UserResponse user = signUp(uniqueUsername("hash"), PASSWORD)
                .expectStatus().isCreated()
                .expectBody(UserResponse.class)
                .returnResult().getResponseBody();

        String hash = jdbcClient.sql("select password_hash from users where id = ?")
                .param(user.id())
                .query(String.class)
                .single();
        assertThat(hash).startsWith("{bcrypt}$2").doesNotContain(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
    }

    @Test
    void neverReturnsThePassword() {
        signUp(uniqueUsername("secret"), PASSWORD)
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.password").doesNotExist()
                .jsonPath("$.passwordHash").doesNotExist();
    }

    @Test
    void refusesATakenUsernameInAnyLetterCase() {
        String username = uniqueUsername("taken");
        signUp(username.toLowerCase(), PASSWORD).expectStatus().isCreated();

        signUp(username.toUpperCase(), "another password")
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Username taken");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "abcdefghijklmnopqrstu", "two words", "dash-ed", "Şerhat", "serhat!"})
    void refusesAUsernameThatBreaksTheRules(String username) {
        signUp(username, PASSWORD)
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    /**
     * These names can't be made unique without changing their length, so the test removes them first.
     */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "abcdefghijklmnopqrst", "Under_Score_9"})
    void acceptsUsernamesAtTheLimits(String username) {
        jdbcClient.sql("delete from users where lower(username) = lower(?)").param(username).update();

        signUp(username, PASSWORD).expectStatus().isCreated();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "seven77",
            // 37 × ü is 37 characters but 74 bytes, over bcrypt's limit of 72
            "üüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüü",
            "1234567890123456789012345678901234567890123456789012345678901234567890123"})
    void refusesAPasswordThatBreaksTheRules(String password) {
        signUp(uniqueUsername("pw"), password)
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @ParameterizedTest
    @ValueSource(strings = {"eight888",
            // 36 × ü is exactly 72 bytes
            "üüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüüü",
            "123456789012345678901234567890123456789012345678901234567890123456789012"})
    void acceptsPasswordsAtTheLimits(String password) {
        signUp(uniqueUsername("pw"), password).expectStatus().isCreated();
    }

    @Test
    void refusesAMissingFieldOrAnotherField() {
        sendWithToken(Map.of("username", uniqueUsername("missing"))).expectStatus().isBadRequest();
        sendWithToken(Map.of("username", uniqueUsername("extra"), "password", PASSWORD, "admin", true))
                .expectStatus().isBadRequest();
    }

    @Test
    void refusesARequestWithoutTheCsrfToken() {
        client.post().uri("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", uniqueUsername("nocsrf"), "password", PASSWORD))
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("CSRF token refused");
    }

    @Test
    void refusesAHeaderThatDoesNotMatchTheCookie() {
        client.post().uri("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", "made-up")
                .body(Map.of("username", uniqueUsername("badcsrf"), "password", PASSWORD))
                .exchange()
                .expectStatus().isForbidden();
    }

    private RestTestClient.ResponseSpec signUp(String username, String password) {
        return sendWithToken(Map.of("username", username, "password", password));
    }

    private RestTestClient.ResponseSpec sendWithToken(Map<String, ?> body) {
        return client.post().uri("/api/users")
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(body)
                .exchange();
    }

    /**
     * A username no other test uses: the prefix plus random hex digits, 20 characters at most.
     */
    private static String uniqueUsername(String prefix) {
        String random = UUID.randomUUID().toString().replace("-", "");
        return prefix + random.substring(0, Math.min(20 - prefix.length(), 12));
    }
}
