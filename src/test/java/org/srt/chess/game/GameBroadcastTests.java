package org.srt.chess.game;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.engine.Color;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Type;
import java.net.URI;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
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
    RestTestClient client;

    @Autowired
    JsonMapper jsonMapper;

    @Autowired
    SimpMessagingTemplate messagingTemplate;

    @MockitoBean
    RandomGenerator colorRandom;

    private static final String SUBSCRIBED = "subscribed";

    WebSocketStompClient stompClient;

    StompSession session;

    /**
     * The messages the subscriber received, as raw JSON, so a test can check that no token is in the text at all.
     */
    final BlockingQueue<String> received = new LinkedBlockingQueue<>();

    GameResponse started;

    @BeforeEach
    void startAFriendGameAndSubscribe() throws Exception {
        given(colorRandom.nextBoolean()).willReturn(true);
        started = start();
        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JsonAsTextConverter());
        session = connect(new WebSocketHttpHeaders());
        subscribe(started.id());
    }

    @AfterEach
    void disconnect() {
        if (session != null && session.isConnected()) {
            session.disconnect();
        }
        stompClient.stop();
    }

    @Test
    void sendsTheGameWhenTheSecondPlayerJoins() throws Exception {
        GameResponse joined = join();

        GameResponse pushed = nextGame();
        assertThat(pushed.id()).isEqualTo(started.id());
        assertThat(pushed.waitingForOpponent()).isFalse();
        assertThat(pushed.legalMoves()).hasSize(20);
        assertThat(pushed.version()).isEqualTo(joined.version());
    }

    @Test
    void sendsTheGameAfterAMove() throws Exception {
        join();
        nextGame();

        GameResponse moved = move(started.playerToken(), "e2e4");

        GameResponse pushed = nextGame();
        assertThat(pushed.fen()).isEqualTo(moved.fen());
        assertThat(pushed.sideToMove()).isEqualTo(Color.BLACK);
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

        assertThat(nextGame().status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void neverSendsATokenOrTheCallersColor() throws Exception {
        GameResponse joined = join();
        move(started.playerToken(), "e2e4");

        for (int i = 0; i < 2; i++) {
            String json = nextMessage();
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
        nextGame();

        client.post().uri("/api/games/{id}/moves", started.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + started.playerToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e5\"}")
                .exchange()
                .expectStatus().isEqualTo(422);
        GameResponse moved = move(started.playerToken(), "e2e4");

        // Messages to one subscriber arrive in order, so if the rejected move had sent anything, it would come first.
        assertThat(nextGame().version()).isEqualTo(moved.version());
    }

    @Test
    void passesNoMessageFromAClientOnToTheSubscribers() throws Exception {
        CompletableFuture<StompHeaders> error = new CompletableFuture<>();
        StompSession sender = connect(new WebSocketHttpHeaders(), new StompSessionHandlerAdapter() {
            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                error.complete(headers);
            }
        });
        sender.send("/topic/games/" + started.id(), "{\"fen\": \"a made-up game\"}");
        // Once the ERROR has come back, the message was stopped; only then may the real change follow.
        assertThat(error.get(5, TimeUnit.SECONDS).getFirst("message")).contains("Clients can't send messages");
        GameResponse joined = join();

        assertThat(nextGame().version()).isEqualTo(joined.version());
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
    void refusesAConnectionFromAnotherWebsite() {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("https://another-site.example");

        assertThatThrownBy(() -> connect(headers)).hasMessageContaining("403");
    }

    private StompSession connect(WebSocketHttpHeaders headers) throws Exception {
        return connect(headers, new StompSessionHandlerAdapter() {
        });
    }

    private StompSession connect(WebSocketHttpHeaders headers, StompSessionHandlerAdapter handler) throws Exception {
        return stompClient.connectAsync(URI.create("ws://localhost:" + port + WebSocketConfiguration.ENDPOINT),
                        headers, new StompHeaders(), handler)
                .get(5, TimeUnit.SECONDS);
    }

    /**
     * Subscribes to the game's topic and waits until the subscription is active, so that no change made right after it
     * can be missed. The simple broker sends no receipts, so the server sends a marker to the topic until the
     * subscriber receives it.
     */
    private void subscribe(UUID id) throws InterruptedException {
        String topic = "/topic/games/" + id;
        session.subscribe(topic, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return String.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((String) payload);
            }
        });
        for (int attempt = 0; attempt < 50; attempt++) {
            messagingTemplate.convertAndSend(topic, SUBSCRIBED);
            if (SUBSCRIBED.equals(received.poll(100, TimeUnit.MILLISECONDS))) {
                // Later markers may still be on their way; they are skipped when reading.
                return;
            }
        }
        throw new AssertionError("the subscription to " + topic + " didn't become active");
    }

    private String nextMessage() throws InterruptedException {
        String json;
        do {
            json = received.poll(5, TimeUnit.SECONDS);
            assertThat(json).as("a message within 5 seconds").isNotNull();
        } while (SUBSCRIBED.equals(json));
        return json;
    }

    private GameResponse nextGame() throws InterruptedException {
        return jsonMapper.readValue(nextMessage(), GameResponse.class);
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
        return client.post().uri("/api/games/{id}/players", started.id())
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

    /**
     * Reads every message as text: the games come as JSON, the subscription markers as plain text.
     */
    private static final class JsonAsTextConverter extends StringMessageConverter {

        JsonAsTextConverter() {
            addSupportedMimeTypes(MimeTypeUtils.APPLICATION_JSON);
        }
    }
}
