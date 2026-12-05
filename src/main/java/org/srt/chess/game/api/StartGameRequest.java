package org.srt.chess.game.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.srt.chess.game.GameMode;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.user.User;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * The body of {@code POST /api/games}. It always names the mode, also for a solo game (#291): a missing mode answers
 * 400. Without a time control, the game has no time limit.
 *
 * @param mode        {@link GameMode#SOLO} for a game one person plays alone, moving both sides, or
 *                    {@link GameMode#FRIEND} for a game against the invited opponent
 * @param timeControl the time control of a friend game, or {@code null} for no time limit (ADR 0018)
 * @param opponent    the username of the only user who may join a friend game, in any letter case (ADR 0021):
 *                    required for a friend game, refused in a solo game, both with 400. A value that can't be a
 *                    username, such as a blank one, is refused with 400 too
 */
record StartGameRequest(
        @Schema(requiredMode = REQUIRED,
                description = "SOLO: one person moves both sides. FRIEND: two players, and the answer makes the "
                        + "caller the first of them")
        @NotNull
        GameMode mode,

        @Schema(nullable = true, description = "Only for FRIEND games: the time control, one of 3+2, 5+0, 10+0, "
                + "10+5 and 30+0. Null or missing for no time limit")
        TimeControl timeControl,

        @Schema(nullable = true, pattern = "^" + User.USERNAME_PATTERN + "$", description = "Only for FRIEND "
                + "games, and required there: the username of the only user who may join, in any letter case")
        @Pattern(regexp = User.USERNAME_PATTERN)
        String opponent) {
}
