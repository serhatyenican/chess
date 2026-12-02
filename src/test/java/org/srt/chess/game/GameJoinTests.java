package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.srt.chess.engine.Color;
import org.srt.chess.user.User;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.srt.chess.user.TestUsers.user;

/**
 * The rules for joining a game, without a database.
 */
class GameJoinTests {

    private final User creator = user("creator");

    private final User joiner = user("joiner");

    @ParameterizedTest
    @EnumSource(Color.class)
    void givesTheJoinerTheColorTheCreatorLeftFree(Color creatorColor) {
        Game game = TestGames.waitingFriendGame(creator, creatorColor, joiner);

        Color joinerColor = game.join(joiner);

        assertThat(joinerColor).isEqualTo(creatorColor.opposite());
        assertThat(game.waitingForOpponent()).isFalse();
        assertThat(game.players())
                .extracting(Player::user, Player::color)
                .containsExactlyInAnyOrder(tuple(creator, creatorColor), tuple(joiner, joinerColor));
        assertThat(game.playerOf(creatorColor)).contains(creator);
        assertThat(game.playerOf(joinerColor)).contains(joiner);
    }

    @Test
    void letsTheInvitedUserJoin() {
        Game game = TestGames.invitingFriendGame(creator, Color.WHITE, joiner);

        assertThat(game.join(joiner)).isEqualTo(Color.BLACK);
        assertThat(game.invitedUser()).as("still says whom the game was meant for").contains(joiner);
    }

    @Test
    void rejectsAJoinBySomeoneWhoIsNotInvited() {
        Game game = TestGames.invitingFriendGame(creator, Color.WHITE, joiner);

        assertThatThrownBy(() -> game.join(user("stranger"))).isInstanceOf(NotInvitedException.class);
        assertThat(game.waitingForOpponent()).isTrue();
    }

    @Test
    void letsAnyoneJoinAGameWithoutAnInvitedUser() {
        Game game = TestGames.waitingFriendGame(creator, Color.WHITE, joiner);

        assertThat(game.invitedUser()).isEmpty();
        assertThat(game.join(user("anyone"))).isEqualTo(Color.BLACK);
    }

    @Test
    void leavesTheSecondSeatFreeUntilSomeoneJoins() {
        Game game = TestGames.waitingFriendGame(creator, Color.WHITE, joiner);

        assertThat(game.playerOf(Color.WHITE)).contains(creator);
        assertThat(game.playerOf(Color.BLACK)).isEmpty();
    }

    @Test
    void givesASoloGameItsOwnerAsTheOnlyPlayerOfBothColors() {
        Game game = Game.start(creator);

        assertThat(game.players())
                .extracting(Player::user, Player::color)
                .containsExactly(tuple(creator, null));
        assertThat(game.playerOf(Color.WHITE)).contains(creator);
        assertThat(game.playerOf(Color.BLACK)).contains(creator);
        assertThat(game.waitingForOpponent()).isFalse();
    }

    @Test
    void rejectsJoiningASoloGame() {
        Game game = Game.start(creator);

        assertThatThrownBy(() -> game.join(joiner))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("is a solo game");
        assertThat(game.players()).hasSize(1);
    }

    @Test
    void rejectsTheCreatorJoiningTheirOwnGame() {
        Game game = TestGames.waitingFriendGame(creator, Color.WHITE, joiner);

        assertThatThrownBy(() -> game.join(creator))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("already has you as a player");
        assertThat(game.players()).hasSize(1);
        assertThat(game.waitingForOpponent()).isTrue();
    }

    @Test
    void rejectsAThirdPlayer() {
        Game game = TestGames.waitingFriendGame(creator, Color.WHITE, joiner);
        game.join(joiner);

        assertThatThrownBy(() -> game.join(user("third")))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("already has two players");
        assertThat(game.players()).hasSize(2);
    }

    @Test
    void rejectsJoiningAGameThatHasEnded() {
        Game game = TestGames.waitingFriendGame(creator, Color.WHITE, joiner);
        game.leave(creator.id());

        assertThatThrownBy(() -> game.join(joiner)).isInstanceOf(GameOverException.class);
        assertThat(game.players()).hasSize(1);
    }
}
