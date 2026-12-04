package org.srt.chess.game.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import org.srt.chess.game.GameMode;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.user.User;

/**
 * The optional body of {@code POST /api/games}. Without a body, or without a mode, the game is a solo game, as in v1.
 * Without a time control, the game has no time limit.
 *
 * @param mode        who plays the game, or {@code null} for a solo game
 * @param timeControl the time control of a friend game, or {@code null} for no time limit (ADR 0018)
 * @param opponent    the username of the only user who may join a friend game, in any letter case (ADR 0021):
 *                    required for a friend game, refused in a solo game, both with 400. A value that can't be a
 *                    username, such as a blank one, is refused with 400 too
 */
record StartGameRequest(
        @Schema(nullable = true, defaultValue = "SOLO",
                description = "SOLO: one person moves both sides. FRIEND: two players, and the answer makes the "
                        + "caller the first of them")
        GameMode mode,

        @Schema(nullable = true, description = "Only for FRIEND games: the time control, one of 3+2, 5+0, 10+0, "
                + "10+5 and 30+0. Null or missing for no time limit")
        TimeControl timeControl,

        @Schema(nullable = true, pattern = "^" + User.USERNAME_PATTERN + "$", description = "Only for FRIEND "
                + "games, and required there: the username of the only user who may join, in any letter case")
        @Pattern(regexp = User.USERNAME_PATTERN)
        String opponent) {
}
