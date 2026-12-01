package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * Who may move, leave and resign in a friend game, and that solo games ignore tokens (ADR 0015, ADR 0017). Without a
 * database.
 */
class GamePlayerRulesTests {

    private final User owner = user("owner");

    private final User whiteUser = user("white");

    private final User blackUser = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final PlayerToken white = PlayerToken.generate();
    private final PlayerToken black = PlayerToken.generate();
    private final PlayerToken stranger = PlayerToken.generate();

    @Test
    void letsEachPlayerMoveOnTheirOwnTurn() {
        Game game = friendGameWithBothPlayers();

        game.play(Move.of("e2e4"), Optional.of(white), NOW);
        game.play(Move.of("e7e5"), Optional.of(black), NOW);

        assertThat(game.moves()).extracting(GameMove::move).containsExactly(Move.of("e2e4"), Move.of("e7e5"));
    }

    @Test
    void rejectsAMoveOnTheOtherPlayersTurn() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), Optional.of(black), NOW))
                .isInstanceOf(NotYourTurnException.class)
                .hasMessage("It is WHITE's turn in game " + game.id());
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWithoutAToken() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.empty(), NOW))
                .isInstanceOf(NotAPlayerException.class);
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWithATokenThatIsNotOneOfThePlayers() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(stranger), NOW))
                .isInstanceOf(NotAPlayerException.class)
                .message().doesNotContain(stranger.value());
        assertUnchanged(game);
    }

    @Test
    void rejectsAMoveWhileWaitingForTheOpponentEvenOnTheCreatorsTurn() {
        Game game = Game.startFriendGame();
        game.addPlayer(whiteUser, Color.WHITE, white.hash());

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(white), NOW))
                .isInstanceOf(WaitingForOpponentException.class);
        assertUnchanged(game);
    }

    @Test
    void saysWaitingRatherThanNotYourTurnToABlackCreator() {
        Game game = Game.startFriendGame();
        game.addPlayer(blackUser, Color.BLACK, black.hash());

        assertThatThrownBy(() -> game.play(Move.of("e7e5"), Optional.of(black), NOW))
                .isInstanceOf(WaitingForOpponentException.class);
    }

    @Test
    void checksTheTokenBeforeWhetherTheGameHasEnded() {
        Game game = friendGameWithBothPlayers();
        game.resign(Optional.of(white), NOW);

        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.empty(), NOW))
                .isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.play(Move.of("e2e4"), Optional.of(white), NOW))
                .isInstanceOf(GameOverException.class);
    }

    @Test
    void rejectsLeavingAGameWithBothPlayersAndSaysToResign() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.leave(Optional.of(black)))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Resign instead: a game between two players ends with a winner");
        assertUnchanged(game);
    }

    @Test
    void checksWhetherTheGameHasEndedBeforeRefusingToLeave() {
        Game game = friendGameWithBothPlayers();
        game.resign(Optional.of(white), NOW);

        assertThatThrownBy(() -> game.leave(Optional.of(black))).isInstanceOf(GameOverException.class);
    }

    @Test
    void letsTheCreatorLeaveWhileWaiting() {
        Game game = Game.startFriendGame();
        game.addPlayer(whiteUser, Color.WHITE, white.hash());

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
        Game game = Game.start(owner);

        game.play(Move.of("e2e4"), Optional.empty(), NOW);
        game.play(Move.of("e7e5"), Optional.of(stranger), NOW);
        game.leave(Optional.of(stranger));

        assertThat(game.moves()).hasSize(2);
        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @ParameterizedTest
    @EnumSource(Color.class)
    void letsEitherPlayerResignAndTheOtherWin(Color resigning) {
        Game game = friendGameWithBothPlayers();

        game.resign(Optional.of(resigning == Color.WHITE ? white : black), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(game.winner()).contains(resigning.opposite());
    }

    @Test
    void letsAPlayerResignOnTheOpponentsTurn() {
        Game game = friendGameWithBothPlayers();

        // White is to move, yet Black may resign: resigning is not a move, and leaves the position as it is.
        game.resign(Optional.of(black), NOW);

        assertThat(game.winner()).contains(Color.WHITE);
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
    }

    @Test
    void rejectsResigningWithoutAPlayersToken() {
        Game game = friendGameWithBothPlayers();

        assertThatThrownBy(() -> game.resign(Optional.empty(), NOW)).isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.resign(Optional.of(stranger), NOW)).isInstanceOf(NotAPlayerException.class);
        assertUnchanged(game);
        assertThat(game.winner()).isEmpty();
    }

    @Test
    void rejectsResigningTwice() {
        Game game = friendGameWithBothPlayers();
        game.resign(Optional.of(white), NOW);

        assertThatThrownBy(() -> game.resign(Optional.of(black), NOW))
                .isInstanceOf(GameOverException.class)
                .hasMessage("Game " + game.id() + " has already ended: RESIGNED");
        assertThat(game.winner()).contains(Color.BLACK);
    }

    @Test
    void rejectsResigningWhileWaitingForTheOpponent() {
        Game game = Game.startFriendGame();
        game.addPlayer(whiteUser, Color.WHITE, white.hash());

        assertThatThrownBy(() -> game.resign(Optional.of(white), NOW)).isInstanceOf(WaitingForOpponentException.class);
        assertUnchanged(game);
    }

    @Test
    void rejectsResigningASoloGameWhateverTheToken() {
        Game game = Game.start(owner);

        assertThatThrownBy(() -> game.resign(Optional.empty(), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Only a player of a friend game can resign: a solo game has no opponent to win");
        assertThatThrownBy(() -> game.resign(Optional.of(stranger), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class);
        assertUnchanged(game);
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
        game.addPlayer(whiteUser, Color.WHITE, white.hash());
        game.join(blackUser, black.hash());
        return game;
    }

    private static void assertUnchanged(Game game) {
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.moves()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }
}
