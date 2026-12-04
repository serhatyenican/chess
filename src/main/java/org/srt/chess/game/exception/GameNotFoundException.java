package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when no game has the requested id. It carries no HTTP status, so callers other than the REST API, such as
 * the STOMP handlers of v2, can use it too. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 404.
 */
public class GameNotFoundException extends RuntimeException {

    public GameNotFoundException(UUID id) {
        super("No game with id " + id);
    }
}
