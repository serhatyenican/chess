package org.srt.chess.game;

import java.util.UUID;

/**
 * Thrown when a logged-in user tries to change a game they aren't a player of: someone else's solo game, or a friend
 * game they haven't joined. {@link GameExceptionHandler} turns it into a 403 (ADR 0020).
 */
class NotAPlayerException extends TitledException {

    NotAPlayerException(UUID id) {
        super("Not a player", "Only the players of game " + id + " may change it");
    }
}
