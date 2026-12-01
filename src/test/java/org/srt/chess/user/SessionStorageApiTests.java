package org.srt.chess.user;

import org.junit.jupiter.api.Test;
import org.srt.chess.ChessApplication;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Login sessions are rows in Postgres, stored by Spring Session JDBC (ADR 0019, #200), so a restart or deploy logs
 * nobody out.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class SessionStorageApiTests {

    @Autowired
    RestTestClient anonymousClient;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    PostgreSQLContainer postgresContainer;

    @Test
    void storesTheLoginInPostgresForThirtyIdleDays() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        Integer maxInactiveSeconds = jdbcClient.sql(
                        "SELECT max_inactive_interval FROM spring_session WHERE principal_name = :username")
                .param("username", user.username())
                .query(Integer.class)
                .single();

        assertThat(Duration.ofSeconds(maxInactiveSeconds)).isEqualTo(Duration.ofDays(30));
    }

    /**
     * The session is read from the database on every request, not kept in the application's memory: once its row is
     * gone, the cookie no longer logs anyone in.
     */
    @Test
    void readsTheSessionFromPostgresOnEveryRequest() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        jdbcClient.sql("DELETE FROM spring_session WHERE principal_name = :username")
                .param("username", user.username())
                .update();

        user.client().get().uri("/api/session")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /**
     * A stored login that can't be read any more, for example written by an incompatible older
     * {@link AuthenticatedUser}, counts as logged out, so the browser can log in again.
     */
    @Test
    void treatsAnUnreadableStoredLoginAsLoggedOut() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        jdbcClient.sql("""
                        UPDATE spring_session_attributes SET attribute_bytes = '\\x00'::bytea
                        WHERE session_primary_id = (SELECT primary_id FROM spring_session WHERE principal_name = :username)
                        """)
                .param("username", user.username())
                .update();

        user.client().get().uri("/api/session")
                .exchange()
                .expectStatus().isUnauthorized();
        // The browser still sends the broken session's cookie when it logs in again.
        user.client().post().uri("/api/session")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", user.username(), "password", LoggedInClient.PASSWORD))
                .exchange()
                .expectStatus().isOk();
    }

    /**
     * A restart, as a deploy does it: a second instance of the application, with nothing in memory from the first, on
     * the same database. The cookie from a login at the first still logs the user in at the second, so the stored
     * login, a serialized {@link AuthenticatedUser}, can be read back by an application that didn't write it.
     */
    @Test
    void keepsTheUserLoggedInAcrossARestart() {
        LoggedInClient user = LoggedInClient.signUp(anonymousClient);

        // As command-line arguments, which win over application.yaml and .env; properties(...) would lose to them.
        try (ConfigurableApplicationContext restarted = new SpringApplicationBuilder(ChessApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + postgresContainer.getJdbcUrl(),
                "--spring.datasource.username=" + postgresContainer.getUsername(),
                "--spring.datasource.password=" + postgresContainer.getPassword())) {
            int port = ((WebServerApplicationContext) restarted).getWebServer().getPort();
            RestTestClient restartedClient = RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();

            restartedClient.get().uri("/api/session")
                    .header("Cookie", user.cookieHeader())
                    .exchange()
                    .expectStatus().isOk()
                    .expectBody()
                    .jsonPath("$.username").isEqualTo(user.username());
        }
    }

    /**
     * On AWS, CloudFront talks to the server over plain HTTP and says with {@code Forwarded: proto=https} that the
     * browser used HTTPS (#122). The session cookie must then be {@code Secure}, so the browser never sends it over
     * plain HTTP. Locally, over HTTP, it can't be.
     */
    @Test
    void marksTheSessionCookieSecureOnlyWhenTheBrowserUsedHttps() {
        String username = LoggedInClient.signUp(anonymousClient).username();

        logIn(username, "proto=https").expectCookie().secure("SESSION", true);
        logIn(username, "proto=http").expectCookie().secure("SESSION", false);
    }

    private RestTestClient.ResponseSpec logIn(String username, String forwarded) {
        String csrfToken = LoggedInClient.csrfToken(anonymousClient);
        return anonymousClient.post().uri("/api/session")
                .header("Forwarded", forwarded)
                .contentType(MediaType.APPLICATION_JSON)
                .cookie("XSRF-TOKEN", csrfToken)
                .header("X-XSRF-TOKEN", csrfToken)
                .body(Map.of("username", username, "password", LoggedInClient.PASSWORD))
                .exchange();
    }
}
