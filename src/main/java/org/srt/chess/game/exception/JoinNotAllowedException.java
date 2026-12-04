package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when someone tries to join a game that has no free seat for them: a solo game, a friend game that already has
 * both players, or their own friend game, since one account can't take both seats (ADR 0020).
 * {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 409. Joining a game that has ended is a
 * {@link GameOverException} instead.
 */
public class JoinNotAllowedException extends TitledException {

    private JoinNotAllowedException(UUID id, String reason) {
        super("Cannot join", "Game " + id + " " + reason);
    }

    public static JoinNotAllowedException soloGame(UUID id) {
        return new JoinNotAllowedException(id, "is a solo game");
    }

    public static JoinNotAllowedException full(UUID id) {
        return new JoinNotAllowedException(id, "already has two players");
    }

    public static JoinNotAllowedException ownGame(UUID id) {
        return new JoinNotAllowedException(id, "already has you as a player");
    }
}
