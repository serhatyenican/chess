package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when a logged-in user tries to change a game they aren't a player of: someone else's solo game, or a friend
 * game they haven't joined; or to see a game that is neither theirs nor one they are invited to (ADR 0021).
 * {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 403 (ADR 0020).
 */
public class NotAPlayerException extends TitledException {

    private NotAPlayerException(String message) {
        super("Not a player", message);
    }

    public static NotAPlayerException change(UUID id) {
        return new NotAPlayerException("Only the players of game " + id + " may change it");
    }

    public static NotAPlayerException see(UUID id) {
        return new NotAPlayerException("Only the players of game " + id + " and its invited user may see it");
    }
}
