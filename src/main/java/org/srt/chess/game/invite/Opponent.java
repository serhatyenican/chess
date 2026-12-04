package org.srt.chess.game.invite;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * A user the logged-in user played a friend game with (#210), to invite again. An object rather than a bare username,
 * so that more about them (such as when you last played) can be added without breaking the API.
 */
public record Opponent(
        @Schema(requiredMode = REQUIRED, description = "Their username, as they wrote it when they signed up")
        String username) {
}
