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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Takes back moves through {@code DELETE /api/games/{id}/moves/{ply}} over real HTTP, against a Testcontainers
 * Postgres (#176).
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class UndoMoveApiTests {

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    @BeforeEach
    void logIn() {
        client = LoggedInClient.sharedFor(anonymousClient).client();
    }

    @Autowired
    JdbcClient jdbcClient;

    @Test
    void takesBackTheLastMoveAndDeletesIt() {
        UUID id = startSoloGame();
        play(id, "e2e4");
        GameResponse moved = play(id, "e7e5");

        GameResponse game = undo(id, 2)
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(game).isNotNull();
        assertThat(game.fen()).isEqualTo("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1");
        assertThat(game.lastMove()).isEqualTo("e2e4");
        assertThat(game.legalMoves()).contains("e7e5");
        assertThat(game.version()).isGreaterThan(moved.version());
        assertThat(storedPlies(id)).containsExactly(1);
        assertThat(get(id)).isEqualTo(game);
    }

    @Test
    void takesBackOnlyOneMoveWhenTheRequestIsSentTwice() {
        UUID id = startSoloGame();
        play(id, "e2e4");
        play(id, "e7e5");
        undo(id, 2).expectStatus().isOk();

        undo(id, 2)
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Move not found")
                .jsonPath("$.detail").isEqualTo("Game " + id + " has no move 2");
        assertThat(storedPlies(id)).containsExactly(1);
    }

    @Test
    void letsACheckmatedSoloGameGoOn() {
        UUID id = startSoloGame();
        List.of("f2f3", "e7e5", "g2g4", "d8h4").forEach(move -> play(id, move));

        GameResponse game = undo(id, 4)
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(game).isNotNull();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.winner()).isNull();
        assertThat(game.legalMoves()).contains("d8h4");
    }

    @Test
    void canPlayAgainAfterTakingBack() {
        UUID id = startSoloGame();
        play(id, "e2e4");
        undo(id, 1).expectStatus().isOk();

        GameResponse game = play(id, "d2d4");

        assertThat(game.lastMove()).isEqualTo("d2d4");
        assertThat(storedPlies(id)).containsExactly(1);
        assertThat(get(id).fen()).isEqualTo("rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq d3 0 1");
    }

    @Test
    void refusesAMoveThatIsNotTheLastOne() {
        UUID id = startSoloGame();
        play(id, "e2e4");
        play(id, "e7e5");

        undo(id, 1)
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Undo not allowed")
                .jsonPath("$.detail").isEqualTo("Game " + id + " can only take back its last move, 2, not move 1");
        assertThat(storedPlies(id)).containsExactly(1, 2);
    }

    @Test
    void refusesAFriendGame() {
        GameResponse started = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mode", "FRIEND"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(started).isNotNull();

        undo(started.id(), 1)
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Undo not allowed");
    }

    @Test
    void refusesAGameThatWasLeft() {
        UUID id = startSoloGame();
        play(id, "e2e4");
        client.patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("status", "LEFT"))
                .exchange()
                .expectStatus().isOk();

        undo(id, 1)
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.detail").isEqualTo("Game " + id + " was left, which is final");
    }

    @Test
    void refusesSomeoneWhoIsNotTheOwner() {
        UUID id = startSoloGame();
        play(id, "e2e4");

        LoggedInClient.watcherFor(anonymousClient).client()
                .delete().uri("/api/games/{id}/moves/{ply}", id, 1)
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Not a player");
        assertThat(storedPlies(id)).containsExactly(1);
    }

    @Test
    void answersAnUnknownGameWithNotFound() {
        UUID id = UUID.randomUUID();

        undo(id, 1)
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.title").isEqualTo("Game not found");
    }

    @Test
    void rejectsAPlyThatIsNotANumber() {
        client.delete().uri("/api/games/{id}/moves/last", UUID.randomUUID())
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    private UUID startSoloGame() {
        GameResponse game = client.post().uri("/api/games")
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game.id();
    }

    private GameResponse play(UUID id, String move) {
        GameResponse game = client.post().uri("/api/games/{id}/moves", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("move", move))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    private RestTestClient.ResponseSpec undo(UUID id, int ply) {
        return client.delete().uri("/api/games/{id}/moves/{ply}", id, ply).exchange();
    }

    private GameResponse get(UUID id) {
        return client.get().uri("/api/games/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
    }

    // The numbers of the stored moves, in order.
    private List<Integer> storedPlies(UUID id) {
        return jdbcClient.sql("select ply from moves where game_id = ? order by ply")
                .param(id)
                .query(Integer.class)
                .list();
    }
}
