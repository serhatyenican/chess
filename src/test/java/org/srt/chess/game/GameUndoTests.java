package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.game.exception.MoveNotFoundException;
import org.srt.chess.game.exception.NotAPlayerException;
import org.srt.chess.game.exception.UndoNotAllowedException;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * Taking back moves in a solo game (#176). Without a database.
 */
class GameUndoTests {

    private final User owner = user("owner");

    private final User white = user("white");

    private final User black = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private static final List<String> FOOLS_MATE = List.of("f2f3", "e7e5", "g2g4", "d8h4");

    @Test
    void takesBackTheLastMove() {
        Game game = soloGameAfter("e2e4", "e7e5");
        String before = soloGameAfter("e2e4").fen();

        game.undo(2, owner.id());

        assertThat(game.fen()).isEqualTo(before);
        assertThat(game.lastMove()).contains(Move.of("e2e4"));
        assertThat(game.moves()).hasSize(1);
    }

    @Test
    void takesBackEveryMoveDownToTheStartingPosition() {
        Game game = soloGameAfter("e2e4", "e7e5", "g1f3");

        List.of(3, 2, 1).forEach(ply -> game.undo(ply, owner.id()));

        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.lastMove()).isEmpty();
    }

    @Test
    void letsACheckmatedGameGoOn() {
        Game game = soloGameAfter(FOOLS_MATE.toArray(String[]::new));
        assertThat(game.status()).isEqualTo(GameStatus.CHECKMATE);

        game.undo(4, owner.id());

        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.winner()).isEmpty();
        assertThat(game.lastMove()).contains(Move.of("g2g4"));
    }

    @Test
    void refusesAMoveThatIsNotTheLastOne() {
        Game game = soloGameAfter("e2e4", "e7e5");

        assertThatThrownBy(() -> game.undo(1, owner.id()))
                .isInstanceOf(UndoNotAllowedException.class)
                .hasMessageEndingWith("can only take back its last move, 2, not move 1");
        assertThat(game.moves()).hasSize(2);
    }

    @Test
    void refusesAMoveThatDoesNotExist() {
        Game game = soloGameAfter("e2e4");

        assertThatThrownBy(() -> game.undo(2, owner.id())).isInstanceOf(MoveNotFoundException.class);
        assertThatThrownBy(() -> game.undo(0, owner.id())).isInstanceOf(MoveNotFoundException.class);
        assertThatThrownBy(() -> Game.start(owner).undo(1, owner.id())).isInstanceOf(MoveNotFoundException.class);
    }

    @Test
    void refusesAFriendGame() {
        Game game = TestGames.friendGame(white, black);
        game.play(Move.of("e2e4"), white.id(), NOW);

        assertThatThrownBy(() -> game.undo(1, white.id()))
                .isInstanceOf(UndoNotAllowedException.class)
                .hasMessageEndingWith("is a friend game: only moves in a solo game can be taken back");
    }

    @Test
    void refusesAGameThatWasLeft() {
        Game game = soloGameAfter("e2e4");
        game.leave(owner.id());

        assertThatThrownBy(() -> game.undo(1, owner.id()))
                .isInstanceOf(UndoNotAllowedException.class)
                .hasMessageEndingWith("was left, which is final");
        assertThat(game.status()).isEqualTo(GameStatus.LEFT);
    }

    @Test
    void refusesSomeoneWhoIsNotTheOwner() {
        Game game = soloGameAfter("e2e4");

        assertThatThrownBy(() -> game.undo(1, white.id())).isInstanceOf(NotAPlayerException.class);
        assertThat(game.moves()).hasSize(1);
    }

    private Game soloGameAfter(String... moves) {
        Game game = Game.start(owner);
        List.of(moves).forEach(move -> game.play(Move.of(move), owner.id(), NOW));
        return game;
    }
}
