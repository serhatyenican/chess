package org.srt.chess.game.live;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.srt.chess.game.FriendGames;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Who may subscribe to a game's live updates over STOMP (#239, #293, ADR 0023): only its players, the same rule as
 * {@code GET /api/games/{id}}. Everyone else, and every destination that isn't a game's topic, gets an
 * {@code ERROR} frame.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GameSubscriptionApiTests {

    @LocalServerPort
    int port;

    @Autowired
    RestTestClient anonymousClient;

    @Autowired
    SimpMessagingTemplate messagingTemplate;

    @Autowired
    JsonMapper jsonMapper;

    final List<StompTestClient> connections = new ArrayList<>();

    LoggedInClient creator;

    LoggedInClient invited;

    LoggedInClient stranger;

    UUID id;

    @BeforeEach
    void startAnInvite() {
        creator = LoggedInClient.sharedFor(anonymousClient);
        invited = LoggedInClient.opponentFor(anonymousClient);
        stranger = LoggedInClient.strangerFor(anonymousClient);
        id = FriendGames.start(creator, invited).id();
    }

    @AfterEach
    void closeConnections() {
        connections.forEach(StompTestClient::close);
    }

    @Test
    void letsAPlayerSubscribeToBothTopics() throws Exception {
        StompTestClient connection = connect(creator);

        connection.subscribe(GameBroadcaster.topic(id));
        connection.subscribe(GameBroadcaster.presenceTopic(id));
    }

    @Test
    void refusesAStrangerBothTopics() throws Exception {
        String notAPlayer = "Only the players of game " + id + " may see it";

        assertThat(connect(stranger).subscribeRefused(GameBroadcaster.topic(id))).isEqualTo(notAPlayer);
        assertThat(connect(stranger).subscribeRefused(GameBroadcaster.presenceTopic(id))).isEqualTo(notAPlayer);
    }

    @Test
    void refusesTheInvitedUserBeforeJoiningAndAfterDeclining() throws Exception {
        String notAPlayer = "Only the players of game " + id + " may see it";

        assertThat(connect(invited).subscribeRefused(GameBroadcaster.topic(id))).isEqualTo(notAPlayer);
        changeStatus(invited, "DECLINED");
        assertThat(connect(invited).subscribeRefused(GameBroadcaster.topic(id))).isEqualTo(notAPlayer);
    }

    @Test
    void letsTheInvitedUserSubscribeOnceTheyJoin() throws Exception {
        FriendGames.join(invited, id);

        StompTestClient connection = connect(invited);
        connection.subscribe(GameBroadcaster.topic(id));
        connection.subscribe(GameBroadcaster.presenceTopic(id));
    }

    @Test
    void refusesAnUnknownGame() throws Exception {
        UUID unknown = UUID.randomUUID();

        assertThat(connect(creator).subscribeRefused(GameBroadcaster.topic(unknown)))
                .isEqualTo("Only the players of game " + unknown + " may see it");
    }

    @Test
    void refusesEveryOtherDestination() throws Exception {
        assertThat(connect(creator).subscribeRefused("/topic/anything"))
                .isEqualTo("No subscriptions to /topic/anything");
    }

    /**
     * Opens a new connection as this user. A refused subscription ends its connection, so each check takes its own.
     */
    private StompTestClient connect(LoggedInClient user) throws Exception {
        StompTestClient connection = StompTestClient.connect(port, user.cookieHeader(), messagingTemplate, jsonMapper);
        connections.add(connection);
        return connection;
    }

    private static void changeStatusOf(LoggedInClient caller, UUID id, String status) {
        caller.client().patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", status))
                .exchange()
                .expectStatus().isOk();
    }

    private void changeStatus(LoggedInClient caller, String status) {
        changeStatusOf(caller, id, status);
    }
}
