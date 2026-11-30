package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Who may move and leave in a friend game, and that solo games ignore tokens (ADR 0015). Without a database.
 */
class GamePlayerRulesTests {

    private final PlayerToken white = PlayerToken.generate();
    private final PlayerToken black = PlayerToken.generate();
    private final PlayerToken stranger = PlayerToken.generate();

    @Test
    void letsEachPlayerMoveOnTheirOwnTurn() {
        Game game = friendGameWithBothPlayers();

        game.play(Move.of("e2e4"), Optional.of(white));
        game.play(Move.of("e7e5"), Optional.of(black));

        assertThat(game.moves()).extracting(GameMove::move).containsExactly(Move.of("e2e4"), Move.of("e7e5"));
    }

    @Test
    void rejectsAMoveOnTheOtherPlayersTurn() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), Optional.of(black)))
                .isInstanceOf(NotYourTurnException.class)
                .hasMessage("It is WHITE's turn in game " + game.id());
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWithoutAToken() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.empty()))
                .isInstanceOf(NotAPlayerException.class);
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWithATokenThatIsNotOneOfThePlayers() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(stranger)))
                .isInstanceOf(NotAPlayerException.class)
                .message().doesNotContain(stranger.value());
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWhileWaitingForTheOpponentEvenOnTheCreatorsTurn() {
        Game game = Game.startFriendGame();
        game.addPlayer(Color.WHITE, white.hash());

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(white)))
                .isInstanceOf(WaitingForOpponentException.class);
        assertUnchanged(game);
    }

    @Test
    void saysWaitingRatherThanNotYourTurnToABlackCreator() {
        Game game = Game.startFriendGame();
        game.addPlayer(Color.BLACK, black.hash());

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), Optional.of(black)))
                .isInstanceOf(WaitingForOpponentException.class);
    }

    @Test
    void checksTheTokenBeforeWhetherTheGameHasEnded() {
        Game game = friendGameWithBothPlayers();
        game.leave(Optional.of(white));

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.empty()))
                .isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(white)))
                .isInstanceOf(GameOverException.class);
    }

    @Test
    void letsEitherPlayerLeave() {
        Game game = friendGameWithBothPlayers();

        game.leave(Optional.of(black));

        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void letsTheCreatorLeaveWhileWaiting() {
        Game game = Game.startFriendGame();
        game.addPlayer(Color.WHITE, white.hash());

        game.leave(Optional.of(white));

        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void rejectsLeavingWithoutAPlayersToken() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.leave(Optional.empty())).isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.leave(Optional.of(stranger))).isInstanceOf(NotAPlayerException.class);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void ignoresTokensInASoloGame() {
        Game game = Game.start();

        game.play(Move.of("e2e4"), Optional.empty());
        game.play(Move.of("e7e5"), Optional.of(stranger));
        game.leave(Optional.of(stranger));

        assertThat(game.moves()).hasSize(2);
        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void knowsTheColorOfEachPlayersToken() {
        Game game = friendGameWithBothPlayers();

        assertThat(game.colorOf(white)).contains(Color.WHITE);
        assertThat(game.colorOf(black)).contains(Color.BLACK);
        assertThat(game.colorOf(stranger)).isEmpty();
        assertThat(game.colorOf(new PlayerToken(white.value()))).as("compared by value, not identity")
                .contains(Color.WHITE);
    }

    private Game friendGameWithBothPlayers() {
        Game game = Game.startFriendGame();
        game.addPlayer(Color.WHITE, white.hash());
        game.join(black.hash());
        return game;
    }

    private static void assertUnchanged(Game game) {
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.moves()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }
}
