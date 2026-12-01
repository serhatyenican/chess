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
 * Runs the clocks of a timed friend game through the REST API, against a Testcontainers Postgres (ADR 0018). The
 * application's clock is replaced by a {@link MutableClock}, so the tests move time by hand instead of waiting. The
 * creator's color is mocked to white.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GameClockApiTests {

    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");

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

    @MockitoBean
    RandomGenerator colorRandom;

    StompTestClient watcher;

    UUID id;
    String white;
    String black;

    @BeforeEach
    void startATimedGameWithBothPlayers() {
        user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        opponent = LoggedInClient.opponentFor(anonymousClient).client();
        CLOCK.set(START);
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse started = post("/api/games", null,
                "{\"mode\": \"FRIEND\", \"timeControl\": {\"minutes\": 3, \"incrementSeconds\": 2}}");
        id = started.id();
        white = started.playerToken();
        black = opponent.post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .playerToken();
    }

    @AfterEach
    void close() {
        if (watcher != null) {
            watcher.close();
        }
    }

    @Test
    void runsNoClockBeforeWhitesFirstMove() {
        CLOCK.advance(Duration.ofSeconds(40));

        GameResponse game = get();

        assertThat(game.whiteTimeLeftMs()).isEqualTo(180_000);
        assertThat(game.runningClock()).isNull();
    }

    @Test
    void startsBlacksClockWithWhitesFirstMove() {
        CLOCK.advance(Duration.ofSeconds(40));

        GameResponse moved = move(white, "e2e4");

        assertThat(moved.whiteTimeLeftMs()).as("White's first move costs nothing").isEqualTo(180_000);
        assertThat(moved.blackTimeLeftMs()).isEqualTo(180_000);
        assertThat(moved.runningClock()).isEqualTo(Color.BLACK);
    }

    @Test
    void chargesTheMoverAndAddsTheIncrement() {
        move(white, "e2e4");
        CLOCK.advance(Duration.ofSeconds(7));

        GameResponse moved = move(black, "e7e5");

        assertThat(moved.blackTimeLeftMs()).isEqualTo(180_000 - 7_000 + 2_000);
        assertThat(moved.whiteTimeLeftMs()).isEqualTo(180_000);
        assertThat(moved.runningClock()).isEqualTo(Color.WHITE);
    }

    @Test
    void showsTheRunningSidesTimeAsOfTheMomentOfTheAnswer() {
        move(white, "e2e4");
        CLOCK.advance(Duration.ofMillis(12_345));

        GameResponse game = get();

        assertThat(game.blackTimeLeftMs()).isEqualTo(180_000 - 12_345);
        assertThat(game.whiteTimeLeftMs()).isEqualTo(180_000);
        assertThat(game.runningClock()).isEqualTo(Color.BLACK);
    }

    @Test
    void pushesTheSameTimesAsTheAnswer() throws Exception {
        watcher = StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper);
        StompTestClient.Subscription game = watcher.subscribe(GameBroadcaster.topic(id));
        move(white, "e2e4");
        game.next(GameResponse.class);
        CLOCK.advance(Duration.ofSeconds(7));

        GameResponse moved = move(black, "e7e5");

        GameResponse pushed = game.next(GameResponse.class);
        assertThat(pushed.version()).isEqualTo(moved.version());
        assertThat(pushed.blackTimeLeftMs()).isEqualTo(moved.blackTimeLeftMs()).isEqualTo(175_000);
        assertThat(pushed.whiteTimeLeftMs()).isEqualTo(moved.whiteTimeLeftMs());
        assertThat(pushed.runningClock()).isEqualTo(Color.WHITE);
    }

    @Test
    void stopsTheClocksWhenAPlayerResigns() {
        move(white, "e2e4");
        CLOCK.advance(Duration.ofSeconds(5));

        GameResponse resigned = changeStatus(black, "RESIGNED");
        CLOCK.advance(Duration.ofSeconds(60));

        assertThat(resigned.runningClock()).isNull();
        assertThat(resigned.blackTimeLeftMs()).isEqualTo(175_000);
        assertThat(get().blackTimeLeftMs()).as("the time left stays as it was at the end").isEqualTo(175_000);
    }

    @Test
    void stopsTheClocksWhenADrawIsAgreed() {
        move(white, "e2e4");
        post("/api/games/{id}/draw-offer", white, null);
        CLOCK.advance(Duration.ofSeconds(9));

        GameResponse drawn = changeStatus(black, "DRAW_AGREED");

        assertThat(drawn.status()).isEqualTo(GameStatus.DRAW_AGREED);
        assertThat(drawn.runningClock()).isNull();
        assertThat(drawn.blackTimeLeftMs()).isEqualTo(171_000);
    }

    @Test
    void stopsTheClocksAtCheckmate() {
        move(white, "f2f3");
        move(black, "e7e5");
        move(white, "g2g4");
        CLOCK.advance(Duration.ofSeconds(3));

        GameResponse mated = move(black, "d8h4");
        CLOCK.advance(Duration.ofSeconds(60));

        assertThat(mated.status()).isEqualTo(GameStatus.CHECKMATE);
        assertThat(mated.runningClock()).isNull();
        // White's first move gains no increment; every later move gains 2 s, the mating move too.
        assertThat(get().whiteTimeLeftMs()).isEqualTo(mated.whiteTimeLeftMs()).isEqualTo(180_000 + 2_000);
        assertThat(get().blackTimeLeftMs()).isEqualTo(180_000 - 3_000 + 2 * 2_000);
    }

    @Test
    void leavesGamesWithoutATimeLimitWithoutClocks() {
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse untimed = post("/api/games", null, "{\"mode\": \"FRIEND\"}");
        String joined = opponent.post().uri("/api/games/{id}/players", untimed.id())
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .playerToken();
        assertThat(joined).isNotNull();

        GameResponse moved = client.post().uri("/api/games/{id}/moves", untimed.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + untimed.playerToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(moved).isNotNull();
        assertThat(moved.timeControl()).isNull();
        assertThat(moved.whiteTimeLeftMs()).isNull();
        assertThat(moved.blackTimeLeftMs()).isNull();
        assertThat(moved.runningClock()).isNull();
    }

    private GameResponse move(String token, String move) {
        return post("/api/games/{id}/moves", token, "{\"move\": \"" + move + "\"}");
    }

    private GameResponse changeStatus(String token, String status) {
        GameResponse game = client.patch().uri("/api/games/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"" + status + "\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    private GameResponse get() {
        GameResponse game = client.get().uri("/api/games/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    /**
     * Sends a {@code POST} that answers 201 with the game, with the token and JSON body if given.
     */
    private GameResponse post(String uri, String token, String body) {
        var request = client.post().uri(uri, id);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        GameResponse game = request.exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }
}
