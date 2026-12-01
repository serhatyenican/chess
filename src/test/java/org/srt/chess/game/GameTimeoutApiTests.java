package org.srt.chess.game;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.engine.Color;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Losing on time through the REST API and the scheduled job, against a Testcontainers Postgres (ADR 0018). The
 * application's clock is a {@link MutableClock}; the tests call the job's method directly, because scheduling is off in
 * the tests. The creator's color is mocked to white.
 * <p>
 * Every game starts as a 3+2 game in which White has played 1. e4, so Black's clock runs and reaches zero 180 seconds
 * after {@link #START}.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GameTimeoutApiTests {

    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");

    private static final Duration BLACKS_TIME = Duration.ofSeconds(180);

    private static final MutableClock CLOCK = new MutableClock(START);

    @TestBean
    Clock clock;

    static Clock clock() {
        return CLOCK;
    }

    @LocalServerPort
    int port;

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    /**
     * The other player of a friend game: one account can't take both seats (ADR 0020).
     */
    RestTestClient opponent;

    LoggedInClient user;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    GameTimeoutJob job;

    @MockitoBean
    RandomGenerator colorRandom;

    StompTestClient watcher;

    UUID id;
    String white;
    String black;

    @BeforeEach
    void startATimedGameAfterWhitesFirstMove() {
        user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        opponent = LoggedInClient.opponentFor(anonymousClient).client();
        CLOCK.set(START);
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse started = startTimedGame();
        id = started.id();
        white = started.playerToken();
        black = join(id);
        move(white, "e2e4").expectStatus().isCreated();
    }

    @AfterEach
    void close() {
        if (watcher != null) {
            watcher.close();
        }
    }

    @Test
    void refusesAMoveAfterTheDeadlineAndEndsTheGameOnTime() {
        CLOCK.advance(BLACKS_TIME);

        move(black, "e7e5")
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Game over")
                .jsonPath("$.detail").isEqualTo("Game " + id + " has already ended: time ran out");

        // A later GET shows the ending, so it was committed although the move's own transaction was rolled back.
        GameResponse game = get(id);
        assertThat(game.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(game.winner()).isEqualTo(Color.WHITE);
        assertThat(game.blackTimeLeftMs()).isZero();
        assertThat(game.runningClock()).isNull();
        assertThat(game.fen()).as("the late move wasn't played").contains(" b ");
    }

    @Test
    void playsAMoveJustBeforeTheDeadline() {
        CLOCK.advance(BLACKS_TIME.minusMillis(1));

        GameResponse moved = move(black, "e7e5")
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(moved).isNotNull();
        assertThat(moved.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(moved.blackTimeLeftMs()).as("1 ms left, plus the increment").isEqualTo(2_001);
    }

    @Test
    void refusesAResignationAfterTheDeadline() {
        // Black's time has run out, so White wins on time, not Black by White's resignation.
        CLOCK.advance(BLACKS_TIME.plusSeconds(1));

        client.patch().uri("/api/games/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + white)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"RESIGNED\"}")
                .exchange()
                .expectStatus().isEqualTo(409);

        GameResponse game = get(id);
        assertThat(game.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(game.winner()).isEqualTo(Color.WHITE);
    }

    @Test
    void refusesTimeoutAsAStatusChange() {
        client.patch().uri("/api/games/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + white)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"TIMEOUT\"}")
                .exchange()
                .expectStatus().isEqualTo(422);
    }

    @Test
    void jobEndsTheGamesWhoseClockHasRunOut() {
        CLOCK.advance(BLACKS_TIME);

        job.endGamesOutOfTime();

        GameResponse game = get(id);
        assertThat(game.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(game.winner()).isEqualTo(Color.WHITE);
        assertThat(game.blackTimeLeftMs()).isZero();
    }

    @Test
    void jobLeavesGamesThatStillHaveTime() {
        // A second game whose clock starts 90 s later, so it is due only at START + 270 s.
        CLOCK.advance(Duration.ofSeconds(90));
        GameResponse later = startTimedGame();
        join(later.id());
        move(later.id(), later.playerToken(), "e2e4").expectStatus().isCreated();
        CLOCK.set(START.plus(BLACKS_TIME));

        job.endGamesOutOfTime();

        assertThat(get(id).status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(get(later.id()).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void pushesTheGameThatEndedOnTime() throws Exception {
        watcher = StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper);
        StompTestClient.Subscription game = watcher.subscribe(GameBroadcaster.topic(id));
        CLOCK.advance(BLACKS_TIME);

        job.endGamesOutOfTime();

        GameResponse pushed = game.next(GameResponse.class);
        assertThat(pushed.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(pushed.winner()).isEqualTo(Color.WHITE);
        assertThat(pushed.blackTimeLeftMs()).isZero();
        assertThat(pushed.version()).isEqualTo(get(id).version());
    }

    private GameResponse startTimedGame() {
        GameResponse game = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\", \"timeControl\": {\"minutes\": 3, \"incrementSeconds\": 2}}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    private String join(UUID game) {
        GameResponse joined = opponent.post().uri("/api/games/{id}/players", game)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(joined).isNotNull();
        return joined.playerToken();
    }

    private RestTestClient.ResponseSpec move(String token, String move) {
        return move(id, token, move);
    }

    private RestTestClient.ResponseSpec move(UUID game, String token, String move) {
        return client.post().uri("/api/games/{id}/moves", game)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"" + move + "\"}")
                .exchange();
    }

    private GameResponse get(UUID game) {
        GameResponse response = client.get().uri("/api/games/{id}", game)
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(response).isNotNull();
        return response;
    }
}
