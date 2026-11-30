package org.srt.chess.game;

import java.util.UUID;

/**
 * Thrown when a request to change a friend game comes without the token of one of its players: no token, an unknown
 * one, or one of another game. {@link GameExceptionHandler} turns it into a 401 (ADR 0015).
 * <p>
 * The message never contains the token, so it can't leak into a log or an answer.
 */
class NotAPlayerException extends TitledException {

    NotAPlayerException(UUID id) {
        super("Not a player", "Only the players of game " + id + " may change it. Send your player token.");
    }
}
