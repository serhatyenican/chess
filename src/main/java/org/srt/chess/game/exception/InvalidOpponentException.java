package org.srt.chess.game.exception;

/**
 * Thrown when a friend game is started for an opponent who can't play it (ADR 0021): a username nobody has, or the
 * caller themselves. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 422: the request is
 * well-formed, but names no one else to play. An opponent in a solo game is a {@link OpponentRequestException} instead.
 */
public class InvalidOpponentException extends TitledException {

    private InvalidOpponentException(String title, String message) {
        super(title, message);
    }

    public static InvalidOpponentException unknown(String username) {
        return new InvalidOpponentException("Unknown opponent", "There is no user named " + username);
    }

    public static InvalidOpponentException yourself() {
        return new InvalidOpponentException("Cannot invite yourself", "The opponent must be another user");
    }
}
