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
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Starts friend games through {@code POST /api/games} over real HTTP, against a Testcontainers Postgres (ADR 0015).
 * <p>
 * The random source for the creator's color is a mock, so the tests choose the color instead of relying on luck.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class StartFriendGameApiTests {

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    String username;

    @BeforeEach
    void logIn() {
        LoggedInClient user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        username = user.username();
    }

    @Autowired
    JdbcClient jdbcClient;

    @MockitoBean
    RandomGenerator colorRandom;

    @Test
    void makesTheCreatorTheFirstPlayer() {
        given(colorRandom.nextBoolean()).willReturn(true);

        GameResponse game = startFriendGame();

        assertThat(game.mode()).isEqualTo(GameMode.FRIEND);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.waitingForOpponent()).isTrue();
        assertThat(game.legalMoves()).as("no moves until both players have joined").isEmpty();
        assertThat(game.yourColor()).isEqualTo(Color.WHITE);
        assertThat(game.playerToken()).matches("[A-Za-z0-9_-]{43}");
        assertThat(game.whitePlayer()).isEqualTo(username);
        assertThat(game.blackPlayer()).as("free until someone joins").isNull();
    }

    @Test
    void asksNotToStoreTheAnswerWithTheToken() {
        client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"mode\": \"FRIEND\"}")
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().cacheControl(CacheControl.noStore());
    }

    @Test
    void picksTheCreatorsColorAtRandom() {
        given(colorRandom.nextBoolean()).willReturn(true, false);

        assertThat(List.of(startFriendGame().yourColor(), startFriendGame().yourColor()))
                .containsExactly(Color.WHITE, Color.BLACK);
    }

    @Test
    void storesOnlyTheHashOfTheToken() {
        given(colorRandom.nextBoolean()).willReturn(false);

        GameResponse game = startFriendGame();

        record StoredPlayer(String color, String tokenHash) {
        }
        assertThat(jdbcClient.sql("select color, token_hash from players where game_id = ?")
                .param(game.id())
                .query(StoredPlayer.class)
                .list())
                .containsExactly(new StoredPlayer("BLACK", new PlayerToken(game.playerToken()).hash()));
    }

    @Test
    void neverShowsTheTokenWhenTheGameIsOpenedAgain() {
        GameResponse game = startFriendGame();

        byte[] body = client.get().uri("/api/games/{id}", game.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.mode").isEqualTo("FRIEND")
                .jsonPath("$.waitingForOpponent").isEqualTo(true)
                .jsonPath("$.legalMoves.length()").isEqualTo(0)
                .jsonPath("$.yourColor").isEmpty()
                .jsonPath("$.playerToken").isEmpty()
                .returnResult()
                .getResponseBody();

        assertThat(body).isNotNull();
        assertThat(new String(body, StandardCharsets.UTF_8)).doesNotContain(game.playerToken());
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
}
