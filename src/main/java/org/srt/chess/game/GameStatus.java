package org.srt.chess.game;

import org.srt.chess.engine.GameState;

/**
 * Whether a stored game goes on, and if not, how it ended.
 * <p>
 * Unlike the engine's {@link org.srt.chess.engine.GameState}, which judges a position alone, this also knows endings
 * that come from what the players did, such as leaving, resigning or agreeing to a draw, losing on time, and declining
 * an invite. The engine's {@code DRAW} is stored as {@link #STALEMATE}, which keeps it apart from
 * {@link #DRAW_AGREED}.
 */
public enum GameStatus {
    IN_PROGRESS,
    CHECKMATE,
    STALEMATE,
    LEFT,
    RESIGNED,
    DRAW_AGREED,
    /**
     * The side to move ran out of time; the other side wins (ADR 0018). Only the server sets it.
     */
    TIMEOUT,
    /**
     * The invited user declined the friend game before joining it (ADR 0021). Nobody wins.
     */
    DECLINED;

    /**
     * Returns the status for the engine's judgement of a position. A position alone never means {@link #LEFT},
     * {@link #RESIGNED}, {@link #DRAW_AGREED}, {@link #TIMEOUT} or {@link #DECLINED}.
     */
    static GameStatus from(GameState state) {
        return switch (state) {
            case IN_PROGRESS -> IN_PROGRESS;
            case CHECKMATE -> CHECKMATE;
            case DRAW -> STALEMATE;
        };
    }
}
