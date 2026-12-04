package org.srt.chess.game.exception;

import org.srt.chess.game.clock.TimeControl;

/**
 * Thrown when a game is started with a time control it can't have: one that isn't in the list, or any time control on a
 * solo game (ADR 0018). {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 400, because the request
 * itself is wrong, whatever the state of any game.
 */
public class InvalidTimeControlException extends TitledException {

    private InvalidTimeControlException(String message) {
        super("Invalid time control", message);
    }

    public static InvalidTimeControlException notAllowed(TimeControl timeControl) {
        return new InvalidTimeControlException(
                timeControl + " is not one of the time controls: " + TimeControl.allowedAsText());
    }

    public static InvalidTimeControlException soloGame() {
        return new InvalidTimeControlException("Only friend games can have a time control, not solo games");
    }
}
