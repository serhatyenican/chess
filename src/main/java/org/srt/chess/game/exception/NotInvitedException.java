package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when a logged-in user tries to join or decline a friend game that is meant for another user (ADR 0021).
 * {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 403: the caller is known, but this invite isn't
 * theirs.
 */
public class NotInvitedException extends TitledException {

    private NotInvitedException(UUID id, String action) {
        super("Not invited", "Only the invited user may " + action + " game " + id);
    }

    public static NotInvitedException join(UUID id) {
        return new NotInvitedException(id, "join");
    }

    public static NotInvitedException decline(UUID id) {
        return new NotInvitedException(id, "decline");
    }
}
