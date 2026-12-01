package org.srt.chess.game;

/**
 * Who plays a game: one person moving both sides, or two players on their own devices (ADR 0015, ADR 0020).
 */
public enum GameMode {
    /**
     * One person moves both sides: the game's only player, its owner. Anyone else with the link only watches.
     */
    SOLO,
    /**
     * Two players, one per color, each a user account. Anyone else with the link only watches.
     */
    FRIEND
}
