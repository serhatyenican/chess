package org.srt.chess.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SanTests {

    /** Writes the move, given in UCI notation, in the position given as FEN. */
    private static String san(String fen, String move) {
        return San.of(Fen.parse(fen), Move.of(move));
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1         | e2e4 | e4
            rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1         | e2e3 | e3
            rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2    | e4d5 | exd5
            rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3    | e5d6 | exd6
            """)
    void writesPawnMoves(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1         | g1f3 | Nf3
            r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 3 4 | b5c6 | Bxc6
            4k3/8/8/8/8/8/8/R3K3 w Q - 0 1                                   | a1a7 | Ra7
            4k3/8/8/8/8/8/8/3QK3 w - - 0 1                                   | d1d4 | Qd4
            4k3/8/8/8/8/8/8/4K3 w - - 0 1                                    | e1d2 | Kd2
            4k3/8/8/8/8/8/3p4/4K3 w - - 0 1                                  | e1d2 | Kxd2
            """)
    void writesPieceMovesWithTheirLetter(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1 | e1g1 | O-O
            r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1 | e1c1 | O-O-O
            r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1 | e8g8 | O-O
            r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1 | e8c8 | O-O-O
            """)
    void writesCastling(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            8/4P3/8/8/8/8/8/k3K3 w - - 0 1   | e7e8q | e8=Q
            8/4P3/8/8/8/8/8/k3K3 w - - 0 1   | e7e8n | e8=N
            3r4/4P3/8/8/8/8/8/k3K3 w - - 0 1 | e7d8q | exd8=Q
            """)
    void writesPromotions(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1    | b1d2 | Nbd2
            4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1    | f1d2 | Nfd2
            4k3/8/8/R7/8/8/8/R3K3 w - - 0 1     | a1a3 | R1a3
            4k3/8/8/R7/8/8/8/R3K3 w - - 0 1     | a5a3 | R5a3
            K7/8/8/8/4Q2Q/k7/8/7Q w - - 0 1     | h4e1 | Qh4e1
            """)
    void tellsTwoPiecesOfTheSameKindApart(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @Test
    void ignoresAPinnedPieceThatCannotMoveToTheSameSquare() {
        // The knight on f3 could jump to d2 too, but the rook on f8 pins it to its king.
        assertThat(san("5r1k/8/8/8/8/5N2/8/1N3K2 w - - 0 1", "b1d2")).isEqualTo("Nd2");
    }

    @ParameterizedTest(name = "{1} is {2}")
    @CsvSource(delimiter = '|', textBlock = """
            4k3/8/8/8/8/8/8/R3K3 w Q - 0 1                                       | a1a8  | Ra8+
            r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4  | h5f7  | Qxf7#
            5k2/8/8/8/8/8/8/4K2R w K - 0 1                                       | e1g1  | O-O+
            7k/4P3/8/8/8/8/8/K7 w - - 0 1                                        | e7e8q | e8=Q+
            """)
    void marksCheckAndCheckmate(String fen, String move, String expected) {
        assertThat(san(fen, move)).isEqualTo(expected);
    }

    @Test
    void refusesAMoveThatIsNotLegal() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> San.of(Position.starting(), Move.of("e2e5")))
                .withMessageContaining("e2e5");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            Fen.STARTING_POSITION,
            "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", // Kiwipete
            "r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1",
    })
    void writesEveryLegalMoveDifferently(String fen) {
        Position position = Fen.parse(fen);

        assertThat(position.legalMoves())
                .extracting(move -> San.of(position, move))
                .doesNotHaveDuplicates();
    }
}
