package org.srt.chess.game.invite;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * The friend games that wait for the logged-in user to join them (#225, ADR 0021).
 */
public record InviteListResponse(
        @Schema(requiredMode = REQUIRED, description = "The newest first, at most " + InviteService.MAX_INVITES + ". "
                + "A joined, declined or cancelled invite is no longer listed.")
        List<Invite> invites) {
}
