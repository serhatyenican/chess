package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.game.exception.GameOverException;
import org.srt.chess.game.exception.NotAPlayerException;
import org.srt.chess.game.exception.NotYourTurnException;
import org.srt.chess.game.exception.StatusChangeNotAllowedException;
import org.srt.chess.game.exception.WaitingForOpponentException;
import org.srt.chess.user.User;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * Who may move, leave and resign in a friend game, and that only its owner changes a solo game (ADR 0017, ADR 0020). Without a
 * database.
 */
class GamePlayerRulesTests {

    private final User owner = user("owner");

    private final User white = user("white");

    private final User black = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final User stranger = user("stranger");

    @Test
    void letsEachPlayerMoveOnTheirOwnTurn() {
        Game game = friendGameWithBothPlayers();

        game.play(Move.of("e2e4"), white.id(), NOW);
        game.play(Move.of("e7e5"), black.id(), NOW);

        assertThat(game.moves()).extracting(GameMove::move).containsExactly(Move.of("e2e4"), Move.of("e7e5"));
    }

    @Test
    void rejectsAMoveOnTheOtherPlayersTurn() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), black.id(), NOW))
                .isInstanceOf(NotYourTurnException.class)
                .hasMessage("It is WHITE's turn in game " + game.id());
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveBySomeoneWhoIsNotOneOfThePlayers() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), stranger.id(), NOW))
                .isInstanceOf(NotAPlayerException.class)
                .hasMessage("Only the players of game " + game.id() + " may change it");
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWhileWaitingForTheOpponentEvenOnTheCreatorsTurn() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), white.id(), NOW))
                .isInstanceOf(WaitingForOpponentException.class);
        assertUnchanged(game);
    }

    @Test
    void saysWaitingRatherThanNotYourTurnToABlackCreator() {
        Game game = TestGames.waitingFriendGame(black, Color.BLACK, white);

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), black.id(), NOW))
                .isInstanceOf(WaitingForOpponentException.class);
    }

    @Test
    void checksWhoTheCallerIsBeforeWhetherTheGameHasEnded() {
        Game game = friendGameWithBothPlayers();
        game.resign(white.id(), NOW);

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), stranger.id(), NOW))
                .isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.play(Move.of("e2e4"), white.id(), NOW))
                .isInstanceOf(GameOverException.class);
    }

    @Test
    void rejectsLeavingAGameWithBothPlayersAndSaysToResign() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.leave(black.id()))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Resign instead: a game between two players ends with a winner");
        assertUnchanged(game);
    }

    @Test
    void checksWhetherTheGameHasEndedBeforeRefusingToLeave() {
        Game game = friendGameWithBothPlayers();
        game.resign(white.id(), NOW);

        assertThatThrownBy(() -> game.leave(black.id())).isInstanceOf(GameOverException.class);
    }

    @Test
    void letsTheCreatorLeaveWhileWaiting() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);

        game.leave(white.id());

        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void rejectsLeavingBySomeoneWhoIsNotOneOfThePlayers() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.leave(stranger.id())).isInstanceOf(NotAPlayerException.class);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void letsTheOwnerOfASoloGameMoveBothSidesAndLeave() {
        Game game = Game.start(owner);

        game.play(Move.of("e2e4"), owner.id(), NOW);
        game.play(Move.of("e7e5"), owner.id(), NOW);
        game.leave(owner.id());

        assertThat(game.moves()).hasSize(2);
        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void letsNobodyButTheOwnerChangeASoloGame() {
        Game game = Game.start(owner);

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), stranger.id(), NOW))
                .isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.leave(stranger.id())).isInstanceOf(NotAPlayerException.class);
        assertUnchanged(game);
    }

    @ParameterizedTest
    @EnumSource(Color.class)
    void letsEitherPlayerResignAndTheOtherWin(Color resigning) {
        Game game = friendGameWithBothPlayers();

        game.resign((resigning == Color.WHITE ? white : black).id(), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(game.winner()).contains(resigning.opposite());
    }

    @Test
    void letsAPlayerResignOnTheOpponentsTurn() {
        Game game = friendGameWithBothPlayers();

        // White is to move, yet Black may resign: resigning is not a move, and leaves the position as it is.
        game.resign(black.id(), NOW);

        assertThat(game.winner()).contains(Color.WHITE);
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
    }

    @Test
    void rejectsResigningBySomeoneWhoIsNotOneOfThePlayers() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.resign(stranger.id(), NOW)).isInstanceOf(NotAPlayerException.class);
        assertUnchanged(game);
        assertThat(game.winner()).isEmpty();
    }

    @Test
    void rejectsResigningTwice() {
        Game game = friendGameWithBothPlayers();
        game.resign(white.id(), NOW);

        assertThatThrownBy(() -> game.resign(black.id(), NOW))
                .isInstanceOf(GameOverException.class)
                .hasMessage("Game " + game.id() + " has already ended: RESIGNED");
        assertThat(game.winner()).contains(Color.BLACK);
    }

    @Test
    void rejectsResigningWhileWaitingForTheOpponent() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);

        assertThatThrownBy(() -> game.resign(white.id(), NOW)).isInstanceOf(WaitingForOpponentException.class);
        assertUnchanged(game);
    }

    @Test
    void rejectsResigningASoloGameWhoeverAsks() {
        Game game = Game.start(owner);

        assertThatThrownBy(() -> game.resign(owner.id(), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Only a player of a friend game can resign: a solo game has no opponent to win");
        assertThatThrownBy(() -> game.resign(stranger.id(), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class);
        assertUnchanged(game);
    }

    @Test
    void knowsTheColorOfEachPlayer() {
        Game game = friendGameWithBothPlayers();

        assertThat(game.colorOf(white.id())).contains(Color.WHITE);
        assertThat(game.colorOf(black.id())).contains(Color.BLACK);
        assertThat(game.colorOf(stranger.id())).isEmpty();
        assertThat(game.isPlayer(white.id())).isTrue();
        assertThat(game.isPlayer(stranger.id())).isFalse();
    }

    @Test
    void knowsTheOwnerOfASoloGameAsAPlayerWithoutAColor() {
        Game game = Game.start(owner);

        assertThat(game.isPlayer(owner.id())).isTrue();
        assertThat(game.colorOf(owner.id())).as("the owner plays both sides").isEmpty();
        assertThat(game.isPlayer(stranger.id())).isFalse();
    }

    private Game friendGameWithBothPlayers() {
        return TestGames.friendGame(white, black);
    }

    private static void assertUnchanged(Game game) {
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.moves()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }
}
