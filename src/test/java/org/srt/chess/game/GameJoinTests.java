package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.srt.chess.engine.Color;
import org.srt.chess.user.User;

import java.util.Optional;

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
        Game game = Game.startFriendGame();
        game.addPlayer(creator, creatorColor, "creator-hash");

        Color joinerColor = game.join(joiner, "joiner-hash");

        assertThat(joinerColor).isEqualTo(creatorColor.opposite());
        assertThat(game.waitingForOpponent()).isFalse();
        assertThat(game.players())
                .extracting(Player::user, Player::color, Player::tokenHash)
                .containsExactlyInAnyOrder(tuple(creator, creatorColor, "creator-hash"),
                        tuple(joiner, joinerColor, "joiner-hash"));
        assertThat(game.playerOf(creatorColor)).contains(creator);
        assertThat(game.playerOf(joinerColor)).contains(joiner);
    }

    @Test
    void leavesTheSecondSeatFreeUntilSomeoneJoins() {
        Game game = Game.startFriendGame();
        game.addPlayer(creator, Color.WHITE, "creator-hash");

        assertThat(game.playerOf(Color.WHITE)).contains(creator);
        assertThat(game.playerOf(Color.BLACK)).isEmpty();
    }

    @Test
    void givesASoloGameItsOwnerAsTheOnlyPlayerOfBothColors() {
        Game game = Game.start(creator);

        assertThat(game.players())
                .extracting(Player::user, Player::color, Player::tokenHash)
                .containsExactly(tuple(creator, null, null));
        assertThat(game.playerOf(Color.WHITE)).contains(creator);
        assertThat(game.playerOf(Color.BLACK)).contains(creator);
        assertThat(game.waitingForOpponent()).isFalse();
    }

    @Test
    void rejectsJoiningASoloGame() {
        Game game = Game.start(creator);

        assertThatThrownBy(() -> game.join(joiner, "hash"))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("is a solo game");
        assertThat(game.players()).hasSize(1);
    }

    @Test
    void rejectsTheCreatorJoiningTheirOwnGame() {
        Game game = Game.startFriendGame();
        game.addPlayer(creator, Color.WHITE, "creator-hash");

        assertThatThrownBy(() -> game.join(creator, "second-hash"))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("already has you as a player");
        assertThat(game.players()).hasSize(1);
        assertThat(game.waitingForOpponent()).isTrue();
    }

    @Test
    void rejectsAThirdPlayer() {
        Game game = Game.startFriendGame();
        game.addPlayer(creator, Color.WHITE, "creator-hash");
        game.join(joiner, "joiner-hash");

        assertThatThrownBy(() -> game.join(user("third"), "third-hash"))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("already has two players");
        assertThat(game.players()).hasSize(2);
    }

    @Test
    void rejectsJoiningAGameThatHasEnded() {
        PlayerToken creatorToken = PlayerToken.generate();
        Game game = Game.startFriendGame();
        game.addPlayer(creator, Color.WHITE, creatorToken.hash());
        game.leave(Optional.of(creatorToken));

        assertThatThrownBy(() -> game.join(joiner, "joiner-hash")).isInstanceOf(GameOverException.class);
        assertThat(game.players()).hasSize(1);
    }
}
