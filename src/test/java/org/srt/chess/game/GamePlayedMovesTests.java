package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.engine.Position;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.srt.chess.user.TestUsers.user;

/**
 * The move list a game sends (#233): every move with its SAN and the position after it. Without a database.
 */
class GamePlayedMovesTests {

    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    private final User owner = user("owner");

    @Test
    void hasNoMovesBeforeTheFirstMove() {
        assertThat(Game.start(owner).playedMoves()).isEmpty();
    }

    @Test
    void writesEachMoveInTheContextOfItsPosition() {
        Game game = soloGameAfter("f2f3", "e7e5", "g2g4", "d8h4"); // Fool's mate

        assertThat(game.playedMoves()).extracting(PlayedMove::san).containsExactly("f3", "e5", "g4", "Qh4#");
    }

    @Test
    void givesThePositionAfterEachMove() {
        List<String> moves = List.of("e2e4", "d7d5", "e4d5", "d8d5");
        Game game = soloGameAfter(moves.toArray(String[]::new));

        Position position = Position.starting();
        List<PlayedMove> played = game.playedMoves();
        for (int i = 0; i < moves.size(); i++) {
            position = position.play(Move.of(moves.get(i)));
            assertThat(played.get(i).ply()).isEqualTo(i + 1);
            assertThat(played.get(i).uci()).isEqualTo(moves.get(i));
            assertThat(played.get(i).fen()).isEqualTo(Fen.toFen(position));
        }
        assertThat(played.getLast().fen()).isEqualTo(game.fen());
    }

    @Test
    void dropsAMoveThatWasTakenBack() {
        Game game = soloGameAfter("e2e4", "e7e5");

        game.undo(2, owner.id());

        assertThat(game.playedMoves()).extracting(PlayedMove::uci).containsExactly("e2e4");
    }

    private Game soloGameAfter(String... moves) {
        Game game = Game.start(owner);
        List.of(moves).forEach(move -> game.play(Move.of(move), owner.id(), NOW));
        return game;
    }
}
