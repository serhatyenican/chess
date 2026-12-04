package org.srt.chess.game;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.srt.chess.game.clock.TimeControl;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Starts friend games with a time control through {@code POST /api/games} over real HTTP, against a Testcontainers
 * Postgres (ADR 0018). The clocks start full and stopped.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class TimedGameApiTests {

    static final List<TimeControl> ALLOWED = TimeControl.ALLOWED;

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    /**
     * Every friend game is for one named opponent (ADR 0021): the context's second user.
     */
    String opponent;

    @BeforeEach
    void logIn() {
        client = LoggedInClient.sharedFor(anonymousClient).client();
        opponent = LoggedInClient.opponentFor(anonymousClient).username();
    }

    /**
     * Adds the opponent to a body that starts a friend game, so the bodies in the tests show only the time control.
     */
    private String withOpponent(String body) {
        return body.replace("\"mode\": \"FRIEND\"", "\"mode\": \"FRIEND\", \"opponent\": \"" + opponent + "\"");
    }

    @ParameterizedTest
    @FieldSource("ALLOWED")
    void startsAFriendGameWithEachAllowedTimeControl(TimeControl timeControl) {
        GameResponse game = start("""
                {"mode": "FRIEND", "timeControl": {"minutes": %d, "incrementSeconds": %d}}"""
                .formatted(timeControl.minutes(), timeControl.incrementSeconds()));

        long fullTime = timeControl.minutes() * 60_000L;
        assertThat(game.timeControl()).isEqualTo(timeControl);
        assertThat(game.whiteTimeLeftMs()).isEqualTo(fullTime);
        assertThat(game.blackTimeLeftMs()).isEqualTo(fullTime);
        assertThat(game.runningClock()).as("no clock runs before White's first move").isNull();
    }

    @Test
    void showsTheTimeControlAndFullClocksWhenTheGameIsLoaded() {
        GameResponse started = start("""
                {"mode": "FRIEND", "timeControl": {"minutes": 10, "incrementSeconds": 5}}""");

        client.get().uri("/api/games/{id}", started.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.timeControl.minutes").isEqualTo(10)
                .jsonPath("$.timeControl.incrementSeconds").isEqualTo(5)
                .jsonPath("$.whiteTimeLeftMs").isEqualTo(600_000)
                .jsonPath("$.blackTimeLeftMs").isEqualTo(600_000)
                .jsonPath("$.runningClock").isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"mode\": \"FRIEND\"}",
            "{\"mode\": \"FRIEND\", \"timeControl\": null}",
            "{\"mode\": \"SOLO\"}",
            "''",
    })
    void showsNoClocksWithoutATimeLimit(String body) {
        var request = client.post().uri("/api/games").contentType(MediaType.APPLICATION_JSON);
        var spec = body.isEmpty() ? request.exchange() : request.body(withOpponent(body)).exchange();

        spec.expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.timeControl").isEmpty()
                .jsonPath("$.whiteTimeLeftMs").isEmpty()
                .jsonPath("$.blackTimeLeftMs").isEmpty()
                .jsonPath("$.runningClock").isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "3 | 0 | 3+0 is not one of the time controls: 3+2, 5+0, 10+0, 10+5, 30+0",
            "0 | 0 | 0+0 is not one of the time controls: 3+2, 5+0, 10+0, 10+5, 30+0",
            "-3 | 2 | -3+2 is not one of the time controls: 3+2, 5+0, 10+0, 10+5, 30+0",
    })
    void rejectsATimeControlThatIsNotInTheList(int minutes, int incrementSeconds, String detail) {
        rejects("""
                {"mode": "FRIEND", "timeControl": {"minutes": %d, "incrementSeconds": %d}}"""
                .formatted(minutes, incrementSeconds))
                .jsonPath("$.title").isEqualTo("Invalid time control")
                .jsonPath("$.detail").isEqualTo(detail);
    }

    @Test
    void rejectsATimeControlOnASoloGame() {
        rejects("""
                {"mode": "SOLO", "timeControl": {"minutes": 3, "incrementSeconds": 2}}""")
                .jsonPath("$.title").isEqualTo("Invalid time control")
                .jsonPath("$.detail").isEqualTo("Only friend games can have a time control, not solo games");
    }

    @Test
    void rejectsATimeControlWithoutAMode() {
        // Without a mode the game is solo, as in v1.
        rejects("""
                {"timeControl": {"minutes": 3, "incrementSeconds": 2}}""")
                .jsonPath("$.title").isEqualTo("Invalid time control");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"minutes\": 5}",
            "{\"incrementSeconds\": 2}",
            "{}",
            "{\"minutes\": 5, \"incrementSeconds\": null}",
            "{\"minutes\": null, \"incrementSeconds\": 0}",
            "{\"minutes\": 3.7, \"incrementSeconds\": 2}",
            "{\"minutes\": 3, \"incrementSeconds\": \"2\"}",
            "{\"minutes\": 3, \"incrementSeconds\": 2, \"name\": \"blitz\"}",
            "{\"minutes\": \"three\", \"incrementSeconds\": 2}",
    })
    void rejectsATimeControlThatCantBeRead(String timeControl) {
        // Each would otherwise quietly start some game: a missing or null field as 0 ({"minutes": 5} as 5+0), a
        // fraction cut off (3.7 as 3), a number in quotes converted.
        rejects("{\"mode\": \"FRIEND\", \"timeControl\": " + timeControl + "}");
    }

    private RestTestClient.BodyContentSpec rejects(String body) {
        return client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(withOpponent(body))
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody();
    }

    private GameResponse start(String body) {
        GameResponse game = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(withOpponent(body))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }
}
