package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * One page of the logged-in user's games (#207).
 * <p>
 * It says only whether another page follows, not how many games there are in all: the list needs no more than a
 * "show more", and that spares a count query (a Spring Data {@code Slice} instead of a {@code Page}).
 */
public record GameListResponse(
        @Schema(requiredMode = REQUIRED, description = "The games on this page: ongoing first, then the one that "
                + "changed last first")
        List<GameSummary> games,

        @Schema(requiredMode = REQUIRED, description = "Whether the next page has more games")
        boolean hasMore) {
}
