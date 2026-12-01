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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Plays friend games over real HTTP, against a Testcontainers Postgres: only the player of the side to move may move,
 * only a player may resign, and the answers say who the caller is (ADR 0015, ADR 0017). The creator's color is mocked
 * to white.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class FriendGameApiTests {

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    /**
     * The other player of a friend game: one account can't take both seats (ADR 0020).
     */
    RestTestClient opponent;

    @MockitoBean
    RandomGenerator colorRandom;

    UUID id;
    String white;
    String black;

    @BeforeEach
    void startAGameWithBothPlayers() {
        client = LoggedInClient.sharedFor(anonymousClient).client();
        opponent = LoggedInClient.opponentFor(anonymousClient).client();
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse started = start();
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

    @Test
    void letsEachPlayerMoveOnTheirOwnTurn() {
        GameResponse afterWhite = move(white, "e2e4")
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(afterWhite).isNotNull();
        assertThat(afterWhite.yourColor()).isEqualTo(Color.WHITE);
        assertThat(afterWhite.playerToken()).isNull();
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
    void rejectsAMoveWithoutATokenWithUnauthorized() {
        expectNotAPlayer(client.post().uri("/api/games/{id}/moves", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange());
    }

    @Test
    void rejectsAMoveWithAnUnknownTokenWithUnauthorized() {
        String unknown = PlayerToken.generate().value();

        String body = expectNotAPlayer(move(unknown, "e2e4"));

        assertThat(body).doesNotContain(unknown);
    }

    @Test
    void rejectsAMoveWithAnotherGamesTokenWithUnauthorized() {
        String otherGames = start().playerToken();

        String body = expectNotAPlayer(move(otherGames, "e2e4"));

        assertThat(body).doesNotContain(otherGames);
    }

    @Test
    void rejectsAMoveWhileWaitingForTheOpponent() {
        GameResponse waiting = start();

        client.post().uri("/api/games/{id}/moves", waiting.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + waiting.playerToken())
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
        assertThat(get(null).yourColor()).isNull();
        assertThat(get(start().playerToken()).yourColor()).as("another game's token").isNull();
        assertThat(get(white).playerToken()).isNull();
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
        GameResponse watched = get(null);
        assertThat(watched.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(watched.winner()).isEqualTo(Color.WHITE);
        assertThat(watched.version()).isEqualTo(resigned.version());
    }

    @Test
    void rejectsResigningWithoutAPlayersToken() {
        expectNotAPlayer(changeStatus(null, "RESIGNED"));
        expectNotAPlayer(changeStatus(PlayerToken.generate().value(), "RESIGNED"));

        assertThat(get(null).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsResigningAGameThatHasEnded() {
        changeStatus(white, "RESIGNED").expectStatus().isOk();

        changeStatus(black, "RESIGNED")
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Game over")
                .jsonPath("$.detail").isEqualTo("Game " + id + " has already ended: RESIGNED");
        assertThat(get(null).winner()).isEqualTo(Color.BLACK);
    }

    @Test
    void rejectsResigningWhileWaitingForTheOpponent() {
        GameResponse waiting = start();

        client.patch().uri("/api/games/{id}", waiting.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + waiting.playerToken())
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

        assertThat(get(null).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void asksForAPlayersTokenBeforeRefusingToLeave() {
        expectNotAPlayer(changeStatus(null, "LEFT"));
        expectNotAPlayer(changeStatus(PlayerToken.generate().value(), "LEFT"));
    }

    @Test
    void ignoresTheTokenInASoloGame() {
        GameResponse solo = client.post().uri("/api/games")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(solo).isNotNull();

        client.post().uri("/api/games/{id}/moves", solo.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + white)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.yourColor").isEmpty();
    }

    private GameResponse start() {
        GameResponse game = client.post().uri("/api/games")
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

    private RestTestClient.ResponseSpec move(String token, String move) {
        return client.post().uri("/api/games/{id}/moves", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"" + move + "\"}")
                .exchange();
    }

    private RestTestClient.ResponseSpec changeStatus(String token, String status) {
        var request = client.patch().uri("/api/games/{id}", id);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return request.contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"" + status + "\"}")
                .exchange();
    }

    private GameResponse get(String token) {
        var request = client.get().uri("/api/games/{id}", id);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        GameResponse game = request.exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    /**
     * Checks the 401 answer and returns its body, so a test can check that it doesn't echo the token.
     */
    private String expectNotAPlayer(RestTestClient.ResponseSpec response) {
        byte[] body = response
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not a player")
                .returnResult()
                .getResponseBody();
        assertThat(body).isNotNull();
        return new String(body, StandardCharsets.UTF_8);
    }
}
