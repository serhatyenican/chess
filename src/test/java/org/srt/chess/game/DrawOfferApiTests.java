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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.UUID;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Offers, withdraws, declines and accepts draws through {@code /api/games/{id}/draw-offer} and
 * {@code PATCH /api/games/{id}} over real HTTP, against a Testcontainers Postgres (ADR 0017). The creator's color is
 * mocked to white.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class DrawOfferApiTests {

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
        GameResponse started = startFriendGame();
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
    void offersADrawThatEveryoneSees() {
        GameResponse before = get(null);

        GameResponse offered = drawOffer(HttpMethod.POST, white)
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(offered).isNotNull();
        assertThat(offered.drawOfferedBy()).isEqualTo(Color.WHITE);
        assertThat(offered.yourColor()).isEqualTo(Color.WHITE);
        assertThat(offered.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(offered.version()).isGreaterThan(before.version());
        assertThat(get(null).drawOfferedBy()).as("a watcher sees the offer").isEqualTo(Color.WHITE);
    }

    @Test
    void letsTheOtherPlayerDecline() {
        drawOffer(HttpMethod.POST, white).expectStatus().isCreated();

        GameResponse declined = drawOffer(HttpMethod.DELETE, black)
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(declined).isNotNull();
        assertThat(declined.drawOfferedBy()).isNull();
        assertThat(declined.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(get(null).drawOfferedBy()).isNull();
    }

    @Test
    void letsTheOffererWithdraw() {
        drawOffer(HttpMethod.POST, black).expectStatus().isCreated();

        drawOffer(HttpMethod.DELETE, black)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.drawOfferedBy").isEmpty();
    }

    @Test
    void letsTheOtherPlayerAccept() {
        drawOffer(HttpMethod.POST, white).expectStatus().isCreated();

        GameResponse agreed = changeStatus(black, "DRAW_AGREED")
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(agreed).isNotNull();
        assertThat(agreed.status()).isEqualTo(GameStatus.DRAW_AGREED);
        assertThat(agreed.winner()).isNull();
        assertThat(agreed.drawOfferedBy()).isNull();
        assertThat(agreed.legalMoves()).isEmpty();
        assertThat(get(null)).usingRecursiveComparison().ignoringFields("yourColor").isEqualTo(agreed);
    }

    @Test
    void clearsTheOfferWhenTheOtherPlayerMoves() {
        drawOffer(HttpMethod.POST, black).expectStatus().isCreated();

        client.post().uri("/api/games/{id}/moves", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + white)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"move\": \"e2e4\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.drawOfferedBy").isEmpty();
        assertThat(get(null).drawOfferedBy()).isNull();
    }

    @Test
    void rejectsAnOfferWithoutAPlayersToken() {
        drawOffer(HttpMethod.POST, null)
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        drawOffer(HttpMethod.POST, PlayerToken.generate().value()).expectStatus().isUnauthorized();

        assertThat(get(null).drawOfferedBy()).isNull();
    }

    @Test
    void rejectsASecondOfferAndTellsTheOpponentToAccept() {
        drawOffer(HttpMethod.POST, white).expectStatus().isCreated();

        expectDrawOfferConflict(drawOffer(HttpMethod.POST, white), "Game " + id + " already has your draw offer");
        expectDrawOfferConflict(drawOffer(HttpMethod.POST, black), "Game " + id + " already has a draw offer from "
                + "your opponent: accept it with {\"status\": \"DRAW_AGREED\"}");
    }

    @Test
    void rejectsRemovingAnOfferThatIsNotThere() {
        expectDrawOfferConflict(drawOffer(HttpMethod.DELETE, black), "Game " + id + " has no open draw offer");
    }

    @Test
    void rejectsRemovingAnOfferWithoutAPlayersToken() {
        drawOffer(HttpMethod.POST, white).expectStatus().isCreated();

        drawOffer(HttpMethod.DELETE, null).expectStatus().isUnauthorized();

        assertThat(get(null).drawOfferedBy()).isEqualTo(Color.WHITE);
    }

    @Test
    void rejectsAcceptingTheCallersOwnOffer() {
        drawOffer(HttpMethod.POST, white).expectStatus().isCreated();

        expectDrawOfferConflict(changeStatus(white, "DRAW_AGREED"),
                "Game " + id + " has only your own draw offer, which your opponent must accept");
        assertThat(get(null).status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingWithoutAnOffer() {
        expectDrawOfferConflict(changeStatus(black, "DRAW_AGREED"), "Game " + id + " has no open draw offer");
    }

    @Test
    void rejectsAnOfferInAGameThatHasEnded() {
        changeStatus(white, "RESIGNED").expectStatus().isOk();

        drawOffer(HttpMethod.POST, black)
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Game over");
    }

    @Test
    void rejectsAnOfferWhileWaitingForTheOpponent() {
        GameResponse waiting = startFriendGame();

        client.post().uri("/api/games/{id}/draw-offer", waiting.id())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + waiting.playerToken())
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Waiting for opponent");
    }

    @Test
    void rejectsAnOfferInASoloGame() {
        UUID solo = client.post().uri("/api/games")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody()
                .id();

        expectDrawOfferConflict(client.post().uri("/api/games/{id}/draw-offer", solo).exchange(),
                "Game " + solo + " is a solo game, which has no draw offers");
    }

    @Test
    void answersAnOfferInAnUnknownGameWithNotFound() {
        client.post().uri("/api/games/{id}/draw-offer", UUID.randomUUID())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + white)
                .exchange()
                .expectStatus().isNotFound();
    }

    private GameResponse startFriendGame() {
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

    private RestTestClient.ResponseSpec drawOffer(HttpMethod method, String token) {
        var request = client.method(method).uri("/api/games/{id}/draw-offer", id);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return request.exchange();
    }

    private RestTestClient.ResponseSpec changeStatus(String token, String status) {
        return client.patch().uri("/api/games/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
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

    private static void expectDrawOfferConflict(RestTestClient.ResponseSpec response, String detail) {
        response.expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Draw offer")
                .jsonPath("$.detail").isEqualTo(detail);
    }
}
