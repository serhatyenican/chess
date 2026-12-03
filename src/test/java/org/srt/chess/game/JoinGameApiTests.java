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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.random.RandomGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Joins friend games through {@code POST /api/games/{id}/players} over real HTTP, against a Testcontainers Postgres
 * (ADR 0015, 0020). The creator's color is mocked to white, so the joiner always plays black.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class JoinGameApiTests {

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient client;

    /**
     * The other player of a friend game: one account can't take both seats (ADR 0020).
     */
    RestTestClient opponent;

    String creatorName;

    String opponentName;

    LoggedInClient creator;

    LoggedInClient joiner;

    @BeforeEach
    void logIn() {
        creator = LoggedInClient.sharedFor(anonymousClient);
        joiner = LoggedInClient.opponentFor(anonymousClient);
        client = creator.client();
        opponent = joiner.client();
        creatorName = creator.username();
        opponentName = joiner.username();
    }

    @Autowired
    JdbcClient jdbcClient;

    @MockitoBean
    RandomGenerator colorRandom;

    @Test
    void makesTheJoinerTheSecondPlayerWithTheFreeColor() {
        given(colorRandom.nextBoolean()).willReturn(true);
        GameResponse started = startFriendGame();

        GameResponse game = opponent.post().uri("/api/games/{id}/players", started.id())
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().valueMatches(HttpHeaders.CACHE_CONTROL, ".*no-store.*")
                .expectHeader().doesNotExist("Location")
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();

        assertThat(game).isNotNull();
        assertThat(game.yourColor()).isEqualTo(Color.BLACK);
        assertThat(game.youPlay()).isTrue();
        assertThat(game.waitingForOpponent()).isFalse();
        assertThat(game.legalMoves()).as("white can move now").hasSize(20);
        assertThat(game.whitePlayer()).isEqualTo(creatorName);
        assertThat(game.blackPlayer()).isEqualTo(opponentName);
        assertThat(jdbcClient.sql("select u.username from players p join users u on u.id = p.user_id "
                        + "where p.game_id = ? and p.color = 'BLACK'")
                .param(game.id()).query(String.class).single()).isEqualTo(opponentName);
    }

    @Test
    void showsTheGameWithBothPlayersWhenItIsOpenedAgain() {
        given(colorRandom.nextBoolean()).willReturn(true);
        UUID id = startFriendGame().id();
        join(id).expectStatus().isCreated();

        client.get().uri("/api/games/{id}", id)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.waitingForOpponent").isEqualTo(false)
                .jsonPath("$.legalMoves.length()").isEqualTo(20)
                .jsonPath("$.yourColor").isEqualTo("WHITE")
                .jsonPath("$.youPlay").isEqualTo(true)
                .jsonPath("$.whitePlayer").isEqualTo(creatorName)
                .jsonPath("$.blackPlayer").isEqualTo(opponentName);
    }

    @Test
    void rejectsTheCreatorJoiningTheirOwnGame() {
        given(colorRandom.nextBoolean()).willReturn(true);
        UUID id = startFriendGame().id();

        client.post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Cannot join")
                .jsonPath("$.detail").isEqualTo("Game " + id + " already has you as a player");
        client.get().uri("/api/games/{id}", id)
                .exchange()
                .expectBody()
                .jsonPath("$.waitingForOpponent").isEqualTo(true)
                .jsonPath("$.blackPlayer").isEmpty();
    }

    @Test
    void rejectsAThirdPlayer() {
        UUID id = startFriendGame().id();
        join(id).expectStatus().isCreated();

        // Someone who isn't invited learns the game is full: the seats are checked before the invite.
        LoggedInClient.strangerFor(anonymousClient).client().post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.detail").isEqualTo("Game " + id + " already has two players");
        // And so does the invited user who already plays it.
        expectConflict(id, "Cannot join", "Game " + id + " already has two players");
    }

    @Test
    void rejectsJoiningASoloGame() {
        UUID id = start("{}").id();

        expectConflict(id, "Cannot join", "Game " + id + " is a solo game");
    }

    @Test
    void rejectsJoiningAGameThatHasEnded() {
        UUID id = startFriendGame().id();
        client.patch().uri("/api/games/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"LEFT\"}")
                .exchange()
                .expectStatus().isOk();

        expectConflict(id, "Game over", "Game " + id + " has already ended: LEFT");
    }

    @Test
    void answersAnUnknownGameWithNotFound() {
        join(UUID.randomUUID()).expectStatus().isNotFound();
    }

    @Test
    void letsOnlyOneOfTwoJoinsAtTheSameMomentIn() throws Exception {
        UUID id = startFriendGame().id();
        // Only the invited user may join (ADR 0021), so the race is between two of their own requests, as from a
        // double click or two tabs. A stranger would be refused with 403 before the race mattered.
        List<RestTestClient> joiners = List.of(opponent, opponent);
        CountDownLatch go = new CountDownLatch(1);

        // Both requests wait at the latch, so they are sent as close together as possible. Whether they really
        // overlap or not, one must get the seat and the other a 409: from the unique seat or the version check if
        // they overlap, from the full game if they don't.
        List<Integer> statuses;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Integer>> joins = joiners.stream()
                    .map(joiner -> executor.submit(() -> {
                        go.await();
                        return joiner.post().uri("/api/games/{id}/players", id).exchange()
                                .returnResult(String.class).getStatus().value();
                    }))
                    .toList();
            go.countDown();
            statuses = joins.stream().map(JoinGameApiTests::result).toList();
        }

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbcClient.sql("select count(*) from players where game_id = ?").param(id).query(Long.class)
                .single()).isEqualTo(2);
    }

    private GameResponse startFriendGame() {
        return FriendGames.start(creator, joiner);
    }

    private GameResponse start(String body) {
        GameResponse game = client.post().uri("/api/games")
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

    private RestTestClient.ResponseSpec join(UUID id) {
        return opponent.post().uri("/api/games/{id}/players", id).exchange();
    }

    private void expectConflict(UUID id, String title, String detail) {
        join(id)
                .expectStatus().isEqualTo(409)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo(title)
                .jsonPath("$.detail").isEqualTo(detail);
    }

    private static int result(Future<Integer> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
