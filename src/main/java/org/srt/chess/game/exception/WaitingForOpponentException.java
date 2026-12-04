package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when someone tries to move in a friend game that still waits for its second player. No moves can be played
 * until both have joined (ADR 0015). {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 409.
 */
public class WaitingForOpponentException extends TitledException {

    public WaitingForOpponentException(UUID id) {
        super("Waiting for opponent", "Game " + id + " still waits for its second player");
    }
}
