package org.srt.chess.game;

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
import org.springframework.test.web.servlet.client.RestTestClient;
import org.srt.chess.game.clock.TimeControl;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Lists the logged-in user's games over real HTTP (#207). Each test signs up fresh users, since the shared test users
 * also play the games of the other test classes.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class ListGamesApiTests {

    @Autowired
    RestTestClient anonymousClient;

    RestTestClient me;

    LoggedInClient myAccount;

    LoggedInClient friend;

    @BeforeEach
    void signUp() {
        myAccount = LoggedInClient.signUp(anonymousClient);
        me = myAccount.client();
        friend = LoggedInClient.signUp(anonymousClient);
    }

    @Test
    void listsMyGamesInProgressFirstThenTheOneThatChangedLastFirst() {
        UUID left = start(me, "{}");
        UUID joined = FriendGames.start(myAccount, friend, new TimeControl(3, 2)).id();
        UUID waiting = FriendGames.start(myAccount, friend).id();
        // Joining changes the game after the waiting one was started, and leaving changes the solo game last.
        friend.client().post().uri("/api/games/{id}/players", joined).exchange().expectStatus().isCreated();
        me.patch().uri("/api/games/{id}", left)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"status\": \"LEFT\"}")
                .exchange()
                .expectStatus().isOk();

        GameListResponse list = list(me, "/api/games");

        assertThat(list.games())
                .extracting(GameSummary::id, GameSummary::mode, GameSummary::opponent, GameSummary::timeControl,
                        GameSummary::status)
                .containsExactly(
                        tuple(joined, GameMode.FRIEND, friend.username(), new TimeControl(3, 2),
                                GameStatus.IN_PROGRESS),
                        tuple(waiting, GameMode.FRIEND, null, null, GameStatus.IN_PROGRESS),
                        tuple(left, GameMode.SOLO, null, null, GameStatus.LEFT));
        assertThat(list.games().getFirst().yourColor()).isIn(Color.WHITE, Color.BLACK);
        assertThat(list.games().getLast().yourColor()).as("the owner of a solo game plays both sides").isNull();
        assertThat(list.hasMore()).isFalse();
    }

    @Test
    void doesNotListTheGamesOfOthers() {
        UUID mine = start(me, "{}");
        start(friend.client(), "{}");
        UUID watched = FriendGames.start(friend, myAccount).id();
        me.get().uri("/api/games/{id}", watched).exchange().expectStatus().isOk();

        assertThat(list(me, "/api/games").games()).extracting(GameSummary::id).containsExactly(mine);
    }

    @Test
    void listsNoGamesForANewUser() {
        GameListResponse list = list(me, "/api/games");

        assertThat(list.games()).isEmpty();
        assertThat(list.hasMore()).isFalse();
    }

    @Test
    void splitsTheGamesIntoPages() {
        UUID oldest = start(me, "{}");
        UUID middle = start(me, "{}");
        UUID newest = start(me, "{}");

        GameListResponse first = list(me, "/api/games?size=2");
        GameListResponse second = list(me, "/api/games?page=1&size=2");

        assertThat(first.games()).extracting(GameSummary::id).containsExactly(newest, middle);
        assertThat(first.hasMore()).isTrue();
        assertThat(second.games()).extracting(GameSummary::id).containsExactly(oldest);
        assertThat(second.hasMore()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "size=many"})
    void refusesAPageOrSizeOutOfRange(String query) {
        me.get().uri("/api/games?" + query)
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void needsLogin() {
        anonymousClient.get().uri("/api/games")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    private static UUID start(RestTestClient client, String body) {
        GameResponse game = client.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game.id();
    }

    private static GameListResponse list(RestTestClient client, String uri) {
        GameListResponse list = client.get().uri(uri)
                .exchange()
                .expectStatus().isOk()
                .expectBody(GameListResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(list).isNotNull();
        return list;
    }
}
