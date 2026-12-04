package org.srt.chess.game.invite;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * The users the logged-in user played a friend game with (#210, ADR 0021): read from the games, not a list anyone
 * keeps.
 */
public record OpponentListResponse(
        @Schema(requiredMode = REQUIRED, description = "Each user once, the one whose last game with you changed last "
                + "first, at most " + InviteService.MAX_RECENT_OPPONENTS + ". Solo games and friend games still "
                + "waiting for their opponent don't count.")
        List<Opponent> opponents) {
}
