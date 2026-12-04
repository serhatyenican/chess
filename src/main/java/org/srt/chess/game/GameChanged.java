package org.srt.chess.game;

import java.time.Instant;

/**
 * Published by {@link GameService} when a game changed: a player joined, a move was played, or the game was left.
 * {@link org.srt.chess.game.live.GameBroadcaster} sends it to the game's subscribers once the transaction has
 * committed (ADR 0016).
 *
 * @param game the game as nobody's own view: without {@code yourColor}, and with {@code youPlay} false, because
 *             every subscriber gets the same message
 */
public record GameChanged(GameResponse game) {

    /**
     * Returns the change for the game as it is at this moment, the same moment the REST answer for the change uses.
     */
    static GameChanged of(Game game, Instant now) {
        return new GameChanged(GameResponse.of(game, now));
    }
}
