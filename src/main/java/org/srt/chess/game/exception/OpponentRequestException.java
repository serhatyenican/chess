package org.srt.chess.game.exception;

/**
 * Thrown when a game is started with an opponent that doesn't fit its mode (ADR 0021): an opponent in a solo game, or a
 * friend game without one. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 400, like a time control
 * on a solo game: the request itself is wrong, whoever it names. A named opponent who can't play the game is an
 * {@link InvalidOpponentException} instead.
 */
public class OpponentRequestException extends TitledException {

    private OpponentRequestException(String message) {
        super("Invalid opponent", message);
    }

    public static OpponentRequestException soloGame() {
        return new OpponentRequestException("Only friend games can have an opponent, not solo games");
    }

    public static OpponentRequestException missing() {
        return new OpponentRequestException("A friend game needs an opponent: the username of the only user who may "
                + "join it");
    }
}
