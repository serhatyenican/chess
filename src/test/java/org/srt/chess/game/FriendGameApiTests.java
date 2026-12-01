package org.srt.chess.game;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Plays friend games over real HTTP, against a Testcontainers Postgres: only the player of the side to move may move,
 * only a player may resign, and the answers say who the caller is (ADR 0017, ADR 0020). Each player is a logged-in
 * account; the creator's color is mocked to white.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class FriendGameApiTests {

    @Autowired
    RestTestClient anonymousClient;

    @MockitoBean
    RandomGenerator colorRandom;

    /**
     * The creator, who plays White.
     */
    RestTestClient white;

    /**
     * The friend who joined, and plays Black.
     */
    RestTestClient black;

    /**
     * Logged in, but not a player of the game.
     */
    RestTestClient watcher;

    UUID id;

    @BeforeEach
    void startAGameWithBothPlayers() {
        white = LoggedInClient.sharedFor(anonymousClient).client();
        black = LoggedInClient.opponentFor(anonymousClient).client();
        watcher = LoggedInClient.watcherFor(anonymousClient).client();
        given(colorRandom.nextBoolean()).willReturn(true);
        id = start().id();
        black.post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isCreated();
    }

    @Test
    void letsEachPlayerMoveOnTheirOwnTurn() {
        GameResponse afterWhite = move(white, "e2e4")
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(afterWhite).isNotNull();
        assertThat(afterWhite.yourColor()).isEqualTo(Color.WHITE);
        assertThat(afterWhite.youPlay()).isTrue();
        assertThat(afterWhite.sideToMove()).isEqualTo(Color.BLACK);

        move(black, "e7e5").expectStatus().isCreated();
    }

    @Test
    void rejectsAMoveOnTheOtherPlayersTurnWithForbidden() {
        move(black, "e7e5")
                .expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not your turn")
                .jsonPath("$.detail").isEqualTo("It is WHITE's turn in game " + id);
    }

    @Test
    void rejectsAMoveBySomeoneWhoIsNotAPlayerWithForbidden() {
        expectNotAPlayer(move(watcher, "e2e4"));

        assertThat(get(white).lastMove()).isNull();
    }

    @Test
    void rejectsAMoveWhileWaitingForTheOpponent() {
        GameResponse waiting = start();

        white.post().uri("/api/games/{id}/moves", waiting.id())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Waiting for opponent");
    }

    @Test
    void showsEachPlayerTheirColorAndAnyoneElseNone() {
        assertThat(get(white).yourColor()).isEqualTo(Color.WHITE);
        assertThat(get(black).yourColor()).isEqualTo(Color.BLACK);
        assertThat(get(watcher).yourColor()).isNull();
        assertThat(get(white).youPlay()).isTrue();
        assertThat(get(black).youPlay()).isTrue();
        assertThat(get(watcher).youPlay()).isFalse();
    }

    @Test
    void letsAPlayerResignAndTheOpponentWin() {
        GameResponse resigned = changeStatus(black, "RESIGNED")
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(resigned).isNotNull();
        assertThat(resigned.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(resigned.winner()).isEqualTo(Color.WHITE);
        assertThat(resigned.legalMoves()).isEmpty();
        assertThat(resigned.yourColor()).isEqualTo(Color.BLACK);
        GameResponse watched = get(watcher);
        assertThat(watched.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(watched.winner()).isEqualTo(Color.WHITE);
        assertThat(watched.version()).isEqualTo(resigned.version());
    }

    @Test
    void rejectsResigningBySomeoneWhoIsNotAPlayer() {
        expectNotAPlayer(changeStatus(watcher, "RESIGNED"));

        assertThat(get(watcher).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsResigningAGameThatHasEnded() {
        changeStatus(white, "RESIGNED").expectStatus().isOk();

        changeStatus(black, "RESIGNED")
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Game over")
                .jsonPath("$.detail").isEqualTo("Game " + id + " has already ended: RESIGNED");
        assertThat(get(watcher).winner()).isEqualTo(Color.BLACK);
    }

    @Test
    void rejectsResigningWhileWaitingForTheOpponent() {
        GameResponse waiting = start();

        white.patch().uri("/api/games/{id}", waiting.id())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"RESIGNED\"}")
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Waiting for opponent");
    }

    @Test
    void rejectsLeavingAGameWithBothPlayersAndSaysToResign() {
        changeStatus(black, "LEFT")
                .expectStatus().isEqualTo(422)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Status change not allowed")
                .jsonPath("$.detail").isEqualTo("Resign instead: a game between two players ends with a winner");

        assertThat(get(watcher).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void checksWhoTheCallerIsBeforeRefusingToLeave() {
        expectNotAPlayer(changeStatus(watcher, "LEFT"));
    }

    @Test
    void letsOnlyTheOwnerMoveInASoloGame() {
        UUID solo = white.post().uri("/api/games")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .id();

        expectNotAPlayer(watcher.post().uri("/api/games/{id}/moves", solo)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange());
        white.post().uri("/api/games/{id}/moves", solo)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.yourColor").isEmpty()
                .jsonPath("$.youPlay").isEqualTo(true);
    }

    private GameResponse start() {
        GameResponse game = white.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    private RestTestClient.ResponseSpec move(RestTestClient caller, String move) {
        return caller.post().uri("/api/games/{id}/moves", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"" + move + "\"}")
                .exchange();
    }

    private RestTestClient.ResponseSpec changeStatus(RestTestClient caller, String status) {
        return caller.patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"" + status + "\"}")
                .exchange();
    }

    private GameResponse get(RestTestClient caller) {
        GameResponse game = caller.get().uri("/api/games/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    /**
     * Checks the 403 for a logged-in user who isn't a player: not a 401, which would end their login in the browser
     * (ADR 0020).
     */
    private static void expectNotAPlayer(RestTestClient.ResponseSpec response) {
        response.expectStatus().isForbidden()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not a player");
    }
}
