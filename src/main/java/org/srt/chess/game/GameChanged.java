package org.srt.chess.game;

import java.time.Instant;

/**
 * Published by {@link GameService} when a game changed: a player joined, a move was played, or the game was left.
 * {@link GameBroadcaster} sends it to everyone watching once the transaction has committed (ADR 0016).
 *
 * @param game the game as anyone sees it who isn't one of its players: without {@code yourColor}, and with
 *             {@code youPlay} false, because it goes to everyone
 */
record GameChanged(GameResponse game) {

    /**
     * Returns the change for the game as it is at this moment, the same moment the REST answer for the change uses.
     */
    static GameChanged of(Game game, Instant now) {
        return new GameChanged(GameResponse.of(game, now));
    }
}
