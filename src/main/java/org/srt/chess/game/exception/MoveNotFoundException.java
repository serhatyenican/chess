package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when a game has no move with the requested number, its ply.
 * {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 404.
 */
public class MoveNotFoundException extends RuntimeException {

    public MoveNotFoundException(UUID id, int ply) {
        super("Game " + id + " has no move " + ply);
    }
}
