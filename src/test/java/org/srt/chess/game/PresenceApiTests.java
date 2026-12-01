package org.srt.chess.game;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Opens a friend game in several STOMP connections, like tabs on different devices, and checks what a watcher
 * subscribed to the game's presence topic receives (ADR 0016). The creator's color is mocked to white.
 * <p>
 * Each connection's frames are handled in order, and a change of presence is pushed before the next frame of the
 * same connection is handled. So after a connection's last frame, the next presence message reflects it, and a test
 * can check that a frame changed nothing by reading the message that the next frame causes.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class PresenceApiTests {

    private static final Presence NOBODY = new Presence(false, false);

    private static final Presence WHITE = new Presence(true, false);

    private static final Presence BOTH = new Presence(true, true);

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
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @MockitoBean
    RandomGenerator colorRandom;

    final List<StompTestClient> connections = new ArrayList<>();

    UUID id;

    String white;

    StompTestClient.Subscription presence;

    @BeforeEach
    void startAFriendGameAndWatchItsPresence() throws Exception {
        user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        opponent = LoggedInClient.opponentFor(anonymousClient).client();
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse started = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        id = started.id();
        white = started.playerToken();
        presence = watch(open(StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper)));
    }

    @AfterEach
    void closeConnections() {
        connections.forEach(StompTestClient::close);
    }

    @Test
    void tellsANewSubscriberWhoIsOnline() throws Exception {
        assertThat(presence.next(Presence.class)).isEqualTo(NOBODY);
        openGame(white);
        assertThat(presence.next(Presence.class)).isEqualTo(WHITE);

        StompTestClient.Subscription latecomer = watch(open(StompTestClient.connect(port, user.cookieHeader(),
                messagingTemplate, jsonMapper)));

        assertThat(latecomer.next(Presence.class)).isEqualTo(WHITE);
    }

    @Test
    void showsEachPlayerWhoHasTheGameOpen() throws Exception {
        String black = join();
        presence.next(Presence.class);

        openGame(white);
        assertThat(presence.next(Presence.class)).isEqualTo(WHITE);

        openGame(black);
        assertThat(presence.next(Presence.class)).isEqualTo(BOTH);
    }

    @Test
    void keepsAPlayerOnlineUntilTheirLastConnectionCloses() throws Exception {
        presence.next(Presence.class);
        StompTestClient firstTab = openGame(white);
        presence.next(Presence.class);
        StompTestClient secondTab = openGame(white);
        presence.next(Presence.class);

        firstTab.disconnect();
        assertThat(presence.next(Presence.class)).as("one tab left").isEqualTo(WHITE);

        // Closed without a DISCONNECT frame, like a tab that is closed or loses its network.
        secondTab.close();
        assertThat(presence.next(Presence.class)).isEqualTo(NOBODY);
    }

    @Test
    void takesAPlayerOfflineWhoUnsubscribes() throws Exception {
        presence.next(Presence.class);
        StompTestClient tab = open(StompTestClient.connectWithToken(port, user.cookieHeader(), white,
                messagingTemplate, jsonMapper));
        StompTestClient.Subscription game = tab.subscribe(GameBroadcaster.topic(id));
        assertThat(presence.next(Presence.class)).isEqualTo(WHITE);

        game.unsubscribe();

        assertThat(presence.next(Presence.class)).isEqualTo(NOBODY);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void neverShowsAConnectionWithoutAPlayersTokenOnline(boolean withToken) throws Exception {
        presence.next(Presence.class);
        StompTestClient tab = open(withToken
                ? StompTestClient.connectWithToken(port, user.cookieHeader(), PlayerToken.generate().value(),
                        messagingTemplate, jsonMapper)
                : StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper));

        tab.subscribe(GameBroadcaster.topic(id));
        // Had the subscription above made anyone online, that push would come before the one for this one.
        tab.subscribe(GameBroadcaster.presenceTopic(id));

        assertThat(presence.next(Presence.class)).isEqualTo(NOBODY);
    }

    @Test
    void neverShowsAPlayerOnlineInAnotherGame() throws Exception {
        presence.next(Presence.class);
        UUID otherGame = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\"}")
                .exchange()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .id();
        StompTestClient tab = open(StompTestClient.connectWithToken(port, user.cookieHeader(), white,
                messagingTemplate, jsonMapper));

        tab.subscribe(GameBroadcaster.topic(otherGame));
        tab.subscribe(GameBroadcaster.presenceTopic(id));

        assertThat(presence.next(Presence.class)).isEqualTo(NOBODY);
    }

    @Test
    void agreesOnHeartbeatsEveryTenSeconds() {
        StompTestClient connection = connections.getFirst();

        assertThat(connection.connectedHeaders().getHeartbeat()).containsExactly(10_000, 10_000);
    }

    /**
     * Opens the game in a new connection with the player's token, as the game page of their browser does.
     */
    private StompTestClient openGame(String token) throws Exception {
        StompTestClient tab = open(StompTestClient.connectWithToken(port, user.cookieHeader(), token,
                messagingTemplate, jsonMapper));
        tab.subscribe(GameBroadcaster.topic(id));
        return tab;
    }

    private StompTestClient open(StompTestClient connection) {
        connections.add(connection);
        return connection;
    }

    private StompTestClient.Subscription watch(StompTestClient connection) throws InterruptedException {
        return connection.subscribe(GameBroadcaster.presenceTopic(id));
    }

    private String join() {
        return opponent.post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .playerToken();
    }
}
