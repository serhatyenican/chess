package org.srt.chess.game.live;

/**
 * Which players of a friend game have it open right now, as pushed to {@code /topic/games/{id}/presence}
 * (ADR 0016).
 *
 * @param whiteOnline whether White has at least one connection to the game
 * @param blackOnline whether Black has at least one connection to the game
 */
record Presence(boolean whiteOnline, boolean blackOnline) {
}
