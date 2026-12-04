package org.srt.chess.game.exception;

import org.srt.chess.engine.Move;

/**
 * Thrown when a well-formed move is not legal in the game's position, for example a pawn moving three squares or a
 * promotion without the piece. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 422.
 */
public class IllegalMoveException extends TitledException {

    public IllegalMoveException(Move move) {
        super("Illegal move", "The move " + move + " is not legal in this position");
    }
}
