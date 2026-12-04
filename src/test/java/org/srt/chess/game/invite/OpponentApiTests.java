package org.srt.chess.game.invite;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.srt.chess.LoggedInClient;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.game.FriendGames;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * {@code GET /api/opponents} over real HTTP (#210). Which games count and in what order is tested on the query itself
 * in {@link InviteRepositoryTests}, where users cost nothing; here each user is a sign-up with bcrypt.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class OpponentApiTests {

    @Autowired
    RestTestClient anonymousClient;

    @Test
    void listsEachPlayerAsTheOthersOpponentOnceTheyPlayed() {
        LoggedInClient creator = LoggedInClient.signUp(anonymousClient);
        LoggedInClient joiner = LoggedInClient.signUp(anonymousClient);

        FriendGames.startAndJoin(creator, joiner);

        assertThat(opponents(creator)).containsExactly(new Opponent(joiner.username()));
        assertThat(opponents(joiner)).containsExactly(new Opponent(creator.username()));
    }

    @Test
    void listsNoOpponentsForANewUser() {
        assertThat(opponents(LoggedInClient.signUp(anonymousClient))).isEmpty();
    }

    @Test
    void needsLogin() {
        anonymousClient.get().uri("/api/opponents")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    private static List<Opponent> opponents(LoggedInClient user) {
        OpponentListResponse response = user.client().get().uri("/api/opponents")
                .exchange()
                .expectStatus().isOk()
                .expectBody(OpponentListResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(response).isNotNull();
        return response.opponents();
    }
}
