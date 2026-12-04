package org.srt.chess.game.exception;

import org.srt.chess.game.GameStatus;

import java.util.UUID;

/**
 * Thrown when a move or another change is made to a game that has already ended.
 * {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 409.
 */
public class GameOverException extends RuntimeException {

    public GameOverException(UUID id, GameStatus status) {
        super("Game " + id + " has already ended: " + (status == GameStatus.TIMEOUT ? "time ran out" : status));
    }
}
