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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Starts friend games through {@code POST /api/games} over real HTTP, against a Testcontainers Postgres (ADR 0020).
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

    /**
     * The body that starts a friend game for the context's second user (ADR 0021).
     */
    String friendGameBody;

    @BeforeEach
    void logIn() {
        LoggedInClient user = LoggedInClient.sharedFor(anonymousClient);
        client = user.client();
        username = user.username();
        friendGameBody = "{\"mode\": \"FRIEND\", \"opponent\": \"%s\"}"
                .formatted(LoggedInClient.opponentFor(anonymousClient).username());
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
        assertThat(game.youPlay()).isTrue();
        assertThat(game.whitePlayer()).isEqualTo(username);
        assertThat(game.blackPlayer()).as("free until someone joins").isNull();
    }

    @Test
    void asksNotToStoreTheAnswer() {
        // Each answer is for the logged-in user; Spring Security marks every answer like this.
        client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(friendGameBody)
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueMatches(HttpHeaders.CACHE_CONTROL, ".*no-store.*");
    }

    @Test
    void picksTheCreatorsColorAtRandom() {
        given(colorRandom.nextBoolean()).willReturn(true, false);

        assertThat(List.of(startFriendGame().yourColor(), startFriendGame().yourColor()))
                .containsExactly(Color.WHITE, Color.BLACK);
    }

    @Test
    void storesTheCreatorAsTheFirstPlayer() {
        given(colorRandom.nextBoolean()).willReturn(false);

        GameResponse game = startFriendGame();

        record StoredPlayer(String color, String username) {
        }
        assertThat(jdbcClient.sql("select p.color, u.username from players p join users u on u.id = p.user_id "
                        + "where p.game_id = ?")
                .param(game.id())
                .query(StoredPlayer.class)
                .list())
                .containsExactly(new StoredPlayer("BLACK", username));
    }

    @Test
    void showsTheCreatorTheirColorWhenTheGameIsOpenedAgain() {
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse game = startFriendGame();

        client.get().uri("/api/games/{id}", game.id())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.mode").isEqualTo("FRIEND")
                .jsonPath("$.waitingForOpponent").isEqualTo(true)
                .jsonPath("$.legalMoves.length()").isEqualTo(0)
                .jsonPath("$.yourColor").isEqualTo("WHITE")
                .jsonPath("$.youPlay").isEqualTo(true);
    }

    private GameResponse startFriendGame() {
        GameResponse game = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(friendGameBody)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }
}
