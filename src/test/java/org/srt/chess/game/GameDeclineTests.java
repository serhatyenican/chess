package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.game.exception.GameOverException;
import org.srt.chess.game.exception.NotInvitedException;
import org.srt.chess.game.exception.StatusChangeNotAllowedException;
import org.srt.chess.user.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * The rules for declining an invite (ADR 0021, #226), without a database.
 */
class GameDeclineTests {

    private final User creator = user("creator");

    private final User invited = user("invited");

    private final Game game = TestGames.waitingFriendGame(creator, Color.WHITE, invited);

    @Test
    void letsTheInvitedUserDecline() {
        game.decline(invited.id());

        assertThat(game.status()).isEqualTo(GameStatus.DECLINED);
        assertThat(game.winner()).isEmpty();
        assertThat(game.waitingForOpponent()).as("still nobody in the second seat").isTrue();
    }

    @Test
    void refusesADeclineByTheCreatorOrAStranger() {
        assertThatThrownBy(() -> game.decline(creator.id())).isInstanceOf(NotInvitedException.class);
        assertThatThrownBy(() -> game.decline(user("stranger").id())).isInstanceOf(NotInvitedException.class);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void refusesADeclineOfASoloGame() {
        Game solo = Game.start(creator);

        assertThatThrownBy(() -> solo.decline(creator.id())).isInstanceOf(NotInvitedException.class);
    }

    @Test
    void refusesADeclineAfterJoining() {
        game.join(invited);

        assertThatThrownBy(() -> game.decline(invited.id()))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessageStartingWith("Resign instead");
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void refusesADeclineOfAGameThatHasEnded() {
        game.leave(creator.id());

        assertThatThrownBy(() -> game.decline(invited.id())).isInstanceOf(GameOverException.class);
        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void refusesAJoinAfterTheDecline() {
        game.decline(invited.id());

        assertThatThrownBy(() -> game.join(invited)).isInstanceOf(GameOverException.class);
    }
}
