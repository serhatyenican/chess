package org.srt.chess.game;

import java.util.UUID;

/**
 * Thrown when someone tries to join a game that has no free seat: a solo game, or a friend game that already has both
 * players. {@link GameExceptionHandler} turns it into a 409. Joining a game that has ended is a
 * {@link GameOverException} instead.
 */
class JoinNotAllowedException extends TitledException {

    private JoinNotAllowedException(UUID id, String reason) {
        super("Cannot join", "Game " + id + " " + reason);
    }

    static JoinNotAllowedException soloGame(UUID id) {
        return new JoinNotAllowedException(id, "is a solo game");
    }

    static JoinNotAllowedException full(UUID id) {
        return new JoinNotAllowedException(id, "already has two players");
    }
}
