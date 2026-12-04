package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when a move can't be taken back (#176): the game is a friend game, it was left, or the move is not the last
 * one. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 409.
 */
public class UndoNotAllowedException extends TitledException {

    private UndoNotAllowedException(UUID id, String reason) {
        super("Undo not allowed", "Game " + id + " " + reason);
    }

    public static UndoNotAllowedException friendGame(UUID id) {
        return new UndoNotAllowedException(id, "is a friend game: only moves in a solo game can be taken back");
    }

    public static UndoNotAllowedException left(UUID id) {
        return new UndoNotAllowedException(id, "was left, which is final");
    }

    public static UndoNotAllowedException notLastMove(UUID id, int ply, int lastPly) {
        return new UndoNotAllowedException(id, "can only take back its last move, " + lastPly + ", not move " + ply);
    }
}
