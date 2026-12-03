package org.srt.chess.game;

/**
 * Who plays a game: one person moving both sides, or two players on their own devices (ADR 0015, ADR 0020).
 */
public enum GameMode {
    /**
     * One person moves both sides: the game's only player, its owner, who is also the only one who sees it.
     */
    SOLO,
    /**
     * Two players, one per color, each a user account: the creator and the user they invited (ADR 0021). Nobody else
     * sees the game.
     */
    FRIEND
}
