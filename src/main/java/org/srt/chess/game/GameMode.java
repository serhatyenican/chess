package org.srt.chess.game;

/**
 * Who plays a game: one person moving both sides, or two players on their own devices (ADR 0015).
 */
public enum GameMode {
    /**
     * One person moves both sides. The game has no players, and anyone with its link may move.
     */
    SOLO,
    /**
     * Two players, one per color, each identified by a secret token. Anyone else with the link only watches.
     */
    FRIEND
}
