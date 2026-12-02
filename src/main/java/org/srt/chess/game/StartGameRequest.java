package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import org.srt.chess.user.User;

/**
 * The optional body of {@code POST /api/games}. Without a body, or without a mode, the game is a solo game, as in v1.
 * Without a time control, the game has no time limit.
 *
 * @param mode        who plays the game, or {@code null} for a solo game
 * @param timeControl the time control of a friend game, or {@code null} for no time limit (ADR 0018)
 * @param opponent    the username of the only user who may join a friend game, in any letter case, or {@code null}
 *                    for a game anyone with the link may join (ADR 0021; required from #237). A value that can't be a
 *                    username, such as a blank one, is refused with 400: treating it as missing would quietly turn an
 *                    invite into a game anyone may join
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
                + "games: the username of the only user who may join, in any letter case. Null or missing for a game "
                + "anyone with the link may join")
        @Pattern(regexp = User.USERNAME_PATTERN)
        String opponent) {
}
