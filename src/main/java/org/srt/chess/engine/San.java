package org.srt.chess.engine;

import java.util.List;
import java.util.Objects;

/**
 * Writes moves in Standard Algebraic Notation (SAN), the way people read them: {@code e4}, {@code Nf3},
 * {@code exd5}, {@code O-O}, {@code e8=Q+} or {@code Qxf7#}, instead of the squares of {@link Move#toString()}.
 * <ul>
 *   <li><b>Pieces</b> start with their uppercase letter ({@code K Q R B N}); pawns have none.</li>
 *   <li><b>Disambiguation</b>: when another piece of the same type could legally move to the same square, the
 *       piece's file is added ({@code Nbd7}); if that doesn't tell them apart, its rank ({@code R1e2}); if neither
 *       does alone, both ({@code Qh4e1}).</li>
 *   <li><b>Captures</b> add {@code x} before the target square. A pawn capture starts with the pawn's file
 *       ({@code exd5}), also en passant, where the target square is empty.</li>
 *   <li><b>Castling</b> is {@code O-O} on the king's side and {@code O-O-O} on the queen's side.</li>
 *   <li><b>Promotion</b> adds {@code =} and the new piece's letter ({@code e8=Q}).</li>
 *   <li><b>Check</b> adds {@code +}, checkmate {@code #}.</li>
 * </ul>
 * Only writing: parsing SAN is not needed.
 *
 * @see <a href="https://www.chessprogramming.org/Algebraic_Chess_Notation#SAN">Standard Algebraic Notation</a>
 */
public final class San {

    private San() {
    }

    /**
     * Returns the move in SAN, e.g. {@code "Nbd7"}, {@code "exd6"}, {@code "O-O"}, {@code "e8=Q+"} or
     * {@code "Qxf7#"}.
     *
     * @throws IllegalArgumentException if the move is not legal in the position
     */
    public static String of(Position position, Move move) {
        Objects.requireNonNull(position, "position must not be null");
        Objects.requireNonNull(move, "move must not be null");
        List<Move> legalMoves = position.legalMoves();
        if (!legalMoves.contains(move)) {
            throw new IllegalArgumentException("move " + move + " is not legal in " + Fen.toFen(position));
        }
        Piece piece = position.board().pieceAt(move.from()).orElseThrow();
        String text = switch (piece.type()) {
            case KING -> isCastling(move) ? castling(move) : pieceMove(position, legalMoves, piece, move);
            case PAWN -> pawnMove(move);
            default -> pieceMove(position, legalMoves, piece, move);
        };
        return text + checkSuffix(position.play(move));
    }

    // A king never moves two files except when castling.
    private static boolean isCastling(Move move) {
        return Math.abs(move.to().file().ordinal() - move.from().file().ordinal()) == 2;
    }

    private static String castling(Move move) {
        return move.to().file().ordinal() > move.from().file().ordinal() ? "O-O" : "O-O-O";
    }

    // A pawn changes its file only when it captures, so this also covers en passant, whose target square is empty.
    private static String pawnMove(Move move) {
        boolean capture = move.from().file() != move.to().file();
        return (capture ? move.from().file().letter() + "x" : "")
                + move.to()
                + (move.isPromotion() ? "=" + Character.toUpperCase(move.promotion().letter()) : "");
    }

    private static String pieceMove(Position position, List<Move> legalMoves, Piece piece, Move move) {
        boolean capture = position.board().pieceAt(move.to()).isPresent();
        return Character.toUpperCase(piece.type().letter())
                + disambiguation(position, legalMoves, piece, move)
                + (capture ? "x" : "")
                + move.to();
    }

    /**
     * Returns what tells the moving piece apart from the other pieces of its kind that could legally move to the
     * same square: nothing if there are none, else its file if that is enough, else its rank, else both.
     */
    private static String disambiguation(Position position, List<Move> legalMoves, Piece piece, Move move) {
        List<Square> rivals = legalMoves.stream()
                .filter(other -> other.to().equals(move.to()) && !other.from().equals(move.from()))
                .map(Move::from)
                .filter(from -> position.board().isOccupiedBy(from, piece))
                .toList();
        if (rivals.isEmpty()) {
            return "";
        }
        Square from = move.from();
        String file = String.valueOf(from.file().letter());
        String rank = String.valueOf((char) ('1' + from.rank()));
        if (rivals.stream().noneMatch(rival -> rival.file() == from.file())) {
            return file;
        }
        if (rivals.stream().noneMatch(rival -> rival.rank() == from.rank())) {
            return rank;
        }
        return file + rank;
    }

    private static String checkSuffix(Position after) {
        if (!after.isInCheck()) {
            return "";
        }
        return after.legalMoves().isEmpty() ? "#" : "+";
    }
}
