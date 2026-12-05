package org.srt.chess.game;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Map;
import java.util.UUID;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Who may read a game with {@code GET /api/games/{id}} (#238, #293, ADR 0023): only its players, whatever its status.
 * Everyone else who is logged in gets 403, also the invited user before they join; there are no watchers.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class GameVisibilityApiTests {

    @Autowired
    RestTestClient anonymousClient;

    LoggedInClient creator;

    LoggedInClient invited;

    LoggedInClient stranger;

    @BeforeEach
    void logIn() {
        creator = LoggedInClient.sharedFor(anonymousClient);
        invited = LoggedInClient.opponentFor(anonymousClient);
        stranger = LoggedInClient.strangerFor(anonymousClient);
    }

    @Test
    void showsASoloGameOnlyToItsOwner() {
        UUID solo = SoloGames.start(creator.client()).id();

        read(creator, solo).expectStatus().isOk();
        expectNotAPlayer(read(invited, solo), solo);
    }

    @Test
    void showsAFriendGameToBothPlayersOnly() {
        UUID id = FriendGames.startAndJoin(creator, invited).id();

        read(creator, id).expectStatus().isOk();
        read(invited, id).expectStatus().isOk();
        expectNotAPlayer(read(stranger, id), id);
    }

    @Test
    void showsAWaitingGameOnlyToItsCreatorNotToItsInvitedUserBeforeTheyJoin() {
        UUID id = FriendGames.start(creator, invited).id();

        read(creator, id).expectStatus().isOk();
        expectNotAPlayer(read(invited, id), id);
        expectNotAPlayer(read(stranger, id), id);
    }

    @Test
    void showsTheGameToTheInvitedUserOnceTheyJoin() {
        UUID id = FriendGames.start(creator, invited).id();
        FriendGames.join(invited, id);

        read(invited, id).expectStatus().isOk()
                .expectBody().jsonPath("$.youPlay").isEqualTo(true);
    }

    @Test
    void showsADeclinedGameOnlyToItsCreator() {
        UUID id = FriendGames.start(creator, invited).id();
        changeStatus(invited, id, "DECLINED");

        read(creator, id).expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("DECLINED");
        expectNotAPlayer(read(invited, id), id);
    }

    @Test
    void showsACancelledGameOnlyToItsCreator() {
        UUID id = FriendGames.start(creator, invited).id();
        changeStatus(creator, id, "LEFT");

        read(creator, id).expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("LEFT");
        expectNotAPlayer(read(invited, id), id);
    }

    @Test
    void answersAnUnknownGameWithNotFound() {
        read(stranger, UUID.randomUUID()).expectStatus().isNotFound();
    }

    private static RestTestClient.ResponseSpec read(LoggedInClient caller, UUID id) {
        return caller.client().get().uri("/api/games/{id}", id).exchange();
    }

    private static void changeStatus(LoggedInClient caller, UUID id, String status) {
        caller.client().patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", status))
                .exchange()
                .expectStatus().isOk();
    }

    private static void expectNotAPlayer(RestTestClient.ResponseSpec response, UUID id) {
        response.expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not a player")
                .jsonPath("$.detail").isEqualTo("Only the players of game " + id + " may see it");
    }
}
