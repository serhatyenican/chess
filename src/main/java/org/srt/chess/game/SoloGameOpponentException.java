package org.srt.chess.game;

/**
 * Thrown when a solo game is started with an opponent (ADR 0021). {@link GameExceptionHandler} turns it into a 400,
 * like a time control on a solo game: the request itself is wrong, whoever it names.
 */
class SoloGameOpponentException extends TitledException {

    SoloGameOpponentException() {
        super("Invalid opponent", "Only friend games can have an opponent, not solo games");
    }
}
