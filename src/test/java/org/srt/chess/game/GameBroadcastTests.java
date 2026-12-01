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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Subscribes to a game's topic with a real STOMP client over a WebSocket, changes the game over REST, and checks what
 * the subscriber receives (ADR 0016). The creator's color is mocked to white.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GameBroadcastTests {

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

    /**
     * The watcher's subscription to the game's topic.
     */
    StompTestClient.Subscription game;

    GameResponse started;

    @BeforeEach
    void startAFriendGameAndSubscribe() throws Exception {
        user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        opponent = LoggedInClient.opponentFor(anonymousClient).client();
        given(colorRandom.nextBoolean()).willReturn(true);
        started = start();
        watcher = StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper);
        game = watcher.subscribe(GameBroadcaster.topic(started.id()));
    }

    @AfterEach
    void close() {
        if (watcher != null) {
            watcher.close();
        }
    }

    @Test
    void sendsTheGameWhenTheSecondPlayerJoins() throws Exception {
        GameResponse joined = join();

        GameResponse pushed = game.next(GameResponse.class);
        assertThat(pushed.id()).isEqualTo(started.id());
        assertThat(pushed.waitingForOpponent()).isFalse();
        assertThat(pushed.legalMoves()).hasSize(20);
        assertThat(pushed.version()).isEqualTo(joined.version());
    }

    @Test
    void sendsTheGameAfterAMove() throws Exception {
        join();
        game.next(GameResponse.class);

        GameResponse moved = move(started.playerToken(), "e2e4");

        GameResponse pushed = game.next(GameResponse.class);
        assertThat(pushed.fen()).isEqualTo(moved.fen());
        assertThat(pushed.sideToMove()).isEqualTo(Color.BLACK);
        assertThat(pushed.lastMove()).isEqualTo("e2e4");
        assertThat(pushed.version()).isEqualTo(moved.version());
    }

    @Test
    void sendsTheGameWhenAPlayerLeaves() throws Exception {
        client.patch().uri("/api/games/{id}", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + started.playerToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"LEFT\"}")
                .exchange()
                .expectStatus().isOk();

        assertThat(game.next(GameResponse.class).status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void sendsTheGameWhenAPlayerResigns() throws Exception {
        join();
        game.next(GameResponse.class);

        GameResponse resigned = client.patch().uri("/api/games/{id}", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + started.playerToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"RESIGNED\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        GameResponse pushed = game.next(GameResponse.class);
        assertThat(pushed.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(pushed.winner()).isEqualTo(Color.BLACK);
        assertThat(pushed.version()).isEqualTo(resigned.version());
    }

    @Test
    void sendsTheGameWhenADrawIsOfferedAndDeclined() throws Exception {
        GameResponse joined = join();
        game.next(GameResponse.class);

        drawOffer(HttpMethod.POST, started.playerToken()).expectStatus().isCreated();
        GameResponse offered = game.next(GameResponse.class);
        drawOffer(HttpMethod.DELETE, joined.playerToken()).expectStatus().isOk();
        GameResponse declined = game.next(GameResponse.class);

        assertThat(offered.drawOfferedBy()).isEqualTo(Color.WHITE);
        assertThat(offered.version()).isGreaterThan(joined.version());
        assertThat(declined.drawOfferedBy()).isNull();
        assertThat(declined.version()).isGreaterThan(offered.version());
    }

    @Test
    void neverSendsATokenOrTheCallersColor() throws Exception {
        GameResponse joined = join();
        move(started.playerToken(), "e2e4");

        for (int i = 0; i < 2; i++) {
            String json = game.next();
            assertThat(json)
                    .doesNotContain(started.playerToken())
                    .doesNotContain(joined.playerToken())
                    .contains("\"yourColor\":null")
                    .contains("\"playerToken\":null");
        }
    }

    @Test
    void sendsNothingForARejectedRequest() throws Exception {
        join();
        game.next(GameResponse.class);

        client.post().uri("/api/games/{id}/moves", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + started.playerToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e5\"}")
                .exchange()
                .expectStatus().isEqualTo(422);
        GameResponse moved = move(started.playerToken(), "e2e4");

        // Messages to one subscriber arrive in order, so if the rejected move had sent anything, it would come first.
        assertThat(game.next(GameResponse.class).version()).isEqualTo(moved.version());
    }

    @Test
    void passesNoMessageFromAClientOnToTheSubscribers() throws Exception {
        try (StompTestClient sender = StompTestClient.connect(port, user.cookieHeader(), messagingTemplate,
                jsonMapper)) {
            sender.send(GameBroadcaster.topic(started.id()), "{\"fen\": \"a made-up game\"}");
            // The sender's frames are handled in order, so once this subscription is active, the SEND was handled
            // too; only then may the real change follow.
            sender.subscribe(GameBroadcaster.presenceTopic(started.id()));
        }
        GameResponse joined = join();

        assertThat(game.next(GameResponse.class).version()).isEqualTo(joined.version());
    }

    @Test
    void givesEveryAnswerAboutAChangeTheVersionThatWasSaved() throws Exception {
        GameResponse joined = join();
        GameResponse moved = move(started.playerToken(), "e2e4");

        assertThat(joined.version()).isGreaterThan(started.version());
        assertThat(moved.version()).isGreaterThan(joined.version());
        assertThat(get().version()).isEqualTo(moved.version());
    }

    @Test
    void refusesAConnectionWithoutLogin() {
        assertThatThrownBy(() -> StompTestClient.connectWithoutLogin(port, messagingTemplate, jsonMapper))
                .hasMessageContaining("401");
    }

    @Test
    void refusesAConnectionFromAnotherWebsite() {
        assertThatThrownBy(() -> StompTestClient.connectFrom("https://another-site.example", port,
                user.cookieHeader(), messagingTemplate, jsonMapper)).hasMessageContaining("403");
    }

    private RestTestClient.ResponseSpec drawOffer(HttpMethod method, String token) {
        return client.method(method).uri("/api/games/{id}/draw-offer", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    private GameResponse start() {
        return client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private GameResponse join() {
        return opponent.post().uri("/api/games/{id}/players", started.id())
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private GameResponse move(String token, String move) {
        return client.post().uri("/api/games/{id}/moves", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"" + move + "\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
    }

    private GameResponse get() {
        return client.get().uri("/api/games/{id}", started.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
    }
}
