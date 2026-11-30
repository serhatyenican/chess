package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The optional body of {@code POST /api/games}. Without a body, or without a mode, the game is a solo game, as in v1.
 *
 * @param mode who plays the game, or {@code null} for a solo game
 */
record StartGameRequest(
        @Schema(nullable = true, defaultValue = "SOLO",
                description = "SOLO: one person moves both sides. FRIEND: two players, and the answer makes the "
                        + "caller the first of them")
        GameMode mode) {
}
