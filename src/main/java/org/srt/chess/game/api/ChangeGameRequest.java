package org.srt.chess.game.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import org.srt.chess.game.GameStatus;

/**
 * The body of {@code PATCH /api/games/{id}}. A status that doesn't exist fails when the body is read (400), while an
 * existing status other than {@code LEFT}, {@code RESIGNED}, {@code DRAW_AGREED} and {@code DECLINED} is rejected by
 * {@link org.srt.chess.game.GameService#changeStatus} (422). {@code TIMEOUT} is among them: only the server ends a
 * game on time.
 *
 * @param status the new status; only {@code LEFT}, {@code RESIGNED}, {@code DRAW_AGREED} and {@code DECLINED} are
 *               allowed
 */
record ChangeGameRequest(
        // The type allows every status, but only these are accepted, so the spec lists only them.
        @Schema(allowableValues = {"LEFT", "RESIGNED", "DRAW_AGREED", "DECLINED"}) @NotNull GameStatus status) {
}
