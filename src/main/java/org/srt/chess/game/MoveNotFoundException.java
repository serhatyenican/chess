package org.srt.chess.game;

import java.util.UUID;

/**
 * Thrown when a game has no move with the requested number, its ply. {@link GameExceptionHandler} turns it into a 404.
 */
class MoveNotFoundException extends RuntimeException {

    MoveNotFoundException(UUID id, int ply) {
        super("Game " + id + " has no move " + ply);
    }
}
