package org.srt.chess.game.invite;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.engine.Color;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.srt.chess.game.FriendGames;
import org.srt.chess.game.GameResponse;
import org.srt.chess.game.GameStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Starts a friend game for one opponent, lists it as an invite and joins it, over real HTTP (#211, #225, ADR 0021).
 * <p>
 * These tests send their own requests, since the opponent in the request is what they are about.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class InviteApiTests {

    @Autowired
    RestTestClient anonymousClient;

    @MockitoBean
    RandomGenerator colorRandom;

    LoggedInClient creator;

    LoggedInClient invited;

    /**
     * Logged in, but not the invited user.
     */
    LoggedInClient stranger;

    @BeforeEach
    void logIn() {
        creator = LoggedInClient.sharedFor(anonymousClient);
        invited = LoggedInClient.opponentFor(anonymousClient);
        stranger = LoggedInClient.strangerFor(anonymousClient);
        given(colorRandom.nextBoolean()).willReturn(true);
    }

    @Test
    void startsAFriendGameForTheOpponent() {
        GameResponse game = start(Map.of("mode", "FRIEND", "opponent", invited.username()));

        assertThat(game.invitedUser()).isEqualTo(invited.username());
        assertThat(game.waitingForOpponent()).isTrue();
        assertThat(game.whitePlayer()).isEqualTo(creator.username());
        assertThat(game.blackPlayer()).as("free until the invited user joins").isNull();
    }

    @Test
    void findsTheOpponentInAnyLetterCaseAndAnswersWithTheirOwnSpelling() {
        GameResponse game = start(Map.of("mode", "FRIEND", "opponent", invited.username().toUpperCase()));

        assertThat(game.invitedUser()).isEqualTo(invited.username());
    }

    @Test
    void letsTheInvitedUserJoin() {
        UUID id = start(Map.of("mode", "FRIEND", "opponent", invited.username())).id();

        GameResponse joined = FriendGames.join(invited, id);

        assertThat(joined.yourColor()).isEqualTo(Color.BLACK);
        assertThat(joined.blackPlayer()).isEqualTo(invited.username());
        assertThat(joined.invitedUser()).as("still says whom the game was meant for").isEqualTo(invited.username());
    }

    @Test
    void refusesAJoinBySomeoneWhoIsNotInvited() {
        UUID id = start(Map.of("mode", "FRIEND", "opponent", invited.username())).id();

        stranger.client().post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not invited")
                .jsonPath("$.detail").isEqualTo("Only the invited user may join game " + id);
        FriendGames.join(invited, id);
    }

    @Test
    void rejectsAnUnknownOpponent() {
        rejects(Map.of("mode", "FRIEND", "opponent", "nobody_" + UUID.randomUUID().toString().substring(0, 8)), 422)
                .jsonPath("$.title").isEqualTo("Unknown opponent");
    }

    @Test
    void rejectsTheCreatorAsOpponentInAnyLetterCase() {
        rejects(Map.of("mode", "FRIEND", "opponent", creator.username().toUpperCase()), 422)
                .jsonPath("$.title").isEqualTo("Cannot invite yourself");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "an na", "ab", "a_name_that_is_too_long"})
    void rejectsAnOpponentThatCannotBeAUsername(String opponent) {
        rejects(Map.of("mode", "FRIEND", "opponent", opponent), 400);
    }

    @Test
    void rejectsAnOpponentInASoloGame() {
        rejects(Map.of("mode", "SOLO", "opponent", invited.username()), 400)
                .jsonPath("$.title").isEqualTo("Invalid opponent");
    }

    @Test
    void rejectsAFriendGameWithoutAnOpponent() {
        rejects(Map.of("mode", "FRIEND"), 400)
                .jsonPath("$.title").isEqualTo("Invalid opponent")
                .jsonPath("$.detail").isEqualTo(
                        "A friend game needs an opponent: the username of the only user who may join it");
    }

    @Test
    void listsTheInviteForTheInvitedUserUntilTheyJoin() {
        UUID id = start(Map.of("mode", "FRIEND", "opponent", invited.username())).id();

        assertThat(invites(invited)).filteredOn(invite -> invite.gameId().equals(id))
                .singleElement()
                .satisfies(invite -> {
                    assertThat(invite.invitedBy()).isEqualTo(creator.username());
                    assertThat(invite.timeControl()).isNull();
                    assertThat(invite.invitedAt()).isNotNull();
                });
        assertThat(invites(creator)).as("the creator isn't invited to their own game")
                .extracting(Invite::gameId).doesNotContain(id);

        FriendGames.join(invited, id);

        assertThat(invites(invited)).extracting(Invite::gameId).doesNotContain(id);
    }

    @Test
    void listingInvitesNeedsLogin() {
        anonymousClient.get().uri("/api/invites")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void letsTheInvitedUserDeclineSoTheInviteIsGoneAndCannotBeJoined() {
        UUID id = startInvite();

        GameResponse declined = changeStatus(invited, id, "DECLINED")
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(declined).isNotNull();
        assertThat(declined.status()).isEqualTo(GameStatus.DECLINED);
        assertThat(declined.winner()).isNull();
        assertThat(invites(invited)).extracting(Invite::gameId).doesNotContain(id);
        join(invited, id).expectStatus().isEqualTo(409);
    }

    @Test
    void refusesADeclineBySomeoneOtherThanTheInvitedUser() {
        UUID id = startInvite();

        changeStatus(creator, id, "DECLINED").expectStatus().isForbidden()
                .expectBody().jsonPath("$.title").isEqualTo("Not invited");
        changeStatus(stranger, id, "DECLINED").expectStatus().isForbidden()
                .expectBody().jsonPath("$.detail").isEqualTo("Only the invited user may decline game " + id);
    }

    @Test
    void refusesADeclineAfterJoining() {
        UUID id = startInvite();
        FriendGames.join(invited, id);

        changeStatus(invited, id, "DECLINED").expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.detail").isEqualTo(
                        "Resign instead: a game between two players ends with a winner");
    }

    @Test
    void letsTheCreatorCancelSoTheInviteIsGoneAndCannotBeJoined() {
        UUID id = startInvite();

        // The invited user isn't a player, so can't leave.
        changeStatus(invited, id, "LEFT").expectStatus().isForbidden();
        changeStatus(creator, id, "LEFT").expectStatus().isOk();

        assertThat(invites(invited)).extracting(Invite::gameId).doesNotContain(id);
        join(invited, id).expectStatus().isEqualTo(409);
        // The invite has already ended.
        changeStatus(invited, id, "DECLINED").expectStatus().isEqualTo(409);
    }

    private UUID startInvite() {
        return start(Map.of("mode", "FRIEND", "opponent", invited.username())).id();
    }

    private static RestTestClient.ResponseSpec changeStatus(LoggedInClient caller, UUID id, String status) {
        return caller.client().patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", status))
                .exchange();
    }

    private static RestTestClient.ResponseSpec join(LoggedInClient caller, UUID id) {
        return caller.client().post().uri("/api/games/{id}/players", id).exchange();
    }

    private static List<Invite> invites(LoggedInClient user) {
        InviteListResponse response = user.client().get().uri("/api/invites")
                .exchange()
                .expectStatus().isOk()
                .expectBody(InviteListResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(response).isNotNull();
        return response.invites();
    }

    private GameResponse start(Map<String, String> body) {
        GameResponse game = creator.client().post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    private RestTestClient.BodyContentSpec rejects(Map<String, String> body, int status) {
        return creator.client().post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .expectStatus().isEqualTo(status)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody();
    }
}
