package org.srt.chess.game;

/**
 * Published by {@link GameService} when a game changed: a player joined, a move was played, or the game was left.
 * {@link GameBroadcaster} sends it to everyone watching once the transaction has committed (ADR 0016).
 *
 * @param game the game as anyone sees it who isn't one of its players: without {@code yourColor} and
 *             {@code playerToken}, because it goes to everyone
 */
record GameChanged(GameResponse game) {

    static GameChanged of(Game game) {
        return new GameChanged(GameResponse.of(game));
    }
}
