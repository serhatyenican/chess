package org.srt.chess.game;

import java.util.UUID;

/**
 * Thrown when a logged-in user tries to join a friend game that is meant for another user (ADR 0021).
 * {@link GameExceptionHandler} turns it into a 403: the caller is known, but this seat isn't theirs.
 */
class NotInvitedException extends TitledException {

    NotInvitedException(UUID id) {
        super("Not invited", "Only the invited user may join game " + id);
    }
}
