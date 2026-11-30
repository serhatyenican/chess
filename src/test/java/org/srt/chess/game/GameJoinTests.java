package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.srt.chess.engine.Color;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.util.Optional;

import static org.assertj.core.api.Assertions.tuple;

/**
 * The rules for joining a game, without a database.
 */
class GameJoinTests {

    @ParameterizedTest
    @EnumSource(Color.class)
    void givesTheJoinerTheColorTheCreatorLeftFree(Color creator) {
        Game game = Game.startFriendGame();
        game.addPlayer(creator, "creator-hash");

        Color joiner = game.join("joiner-hash");

        assertThat(joiner).isEqualTo(creator.opposite());
        assertThat(game.waitingForOpponent()).isFalse();
        assertThat(game.players())
                .extracting(Player::color, Player::tokenHash)
                .containsExactlyInAnyOrder(tuple(creator, "creator-hash"), tuple(joiner, "joiner-hash"));
    }

    @Test
    void rejectsJoiningASoloGame() {
        Game game = Game.start();

        assertThatThrownBy(() -> game.join("hash"))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("is a solo game");
        assertThat(game.players()).isEmpty();
    }

    @Test
    void rejectsAThirdPlayer() {
        Game game = Game.startFriendGame();
        game.addPlayer(Color.WHITE, "creator-hash");
        game.join("joiner-hash");

        assertThatThrownBy(() -> game.join("third-hash"))
                .isInstanceOf(JoinNotAllowedException.class)
                .hasMessageEndingWith("already has two players");
        assertThat(game.players()).hasSize(2);
    }

    @Test
    void rejectsJoiningAGameThatHasEnded() {
        PlayerToken creator = PlayerToken.generate();
        Game game = Game.startFriendGame();
        game.addPlayer(Color.WHITE, creator.hash());
        game.leave(Optional.of(creator));

        assertThatThrownBy(() -> game.join("joiner-hash")).isInstanceOf(GameOverException.class);
        assertThat(game.players()).hasSize(1);
    }
}
