package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;
import org.srt.chess.engine.Color;
import org.srt.chess.game.clock.TimeControl;

import java.time.Instant;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * One of the logged-in user's games, as the list of their games shows it (#207): only what a row of that list needs,
 * without the position or the clocks. Opening the game loads the whole {@link GameResponse}.
 * <p>
 * Like {@link GameResponse}, every field is always in the JSON and marked as required (ADR 0012).
 */
public record GameSummary(
        @Schema(requiredMode = REQUIRED, description = "The game's id, also the last part of its URL")
        UUID id,

        @Schema(requiredMode = REQUIRED, description = "Who plays the game: one person moving both sides, or two "
                + "players on their own devices")
        GameMode mode,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The username of the other player; null in a "
                + "solo game, and in a friend game that still waits for its second player")
        String opponent,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The username of the user a friend game is "
                + "meant for (ADR 0021), so a game that waits for them, or that they declined, can name them; null in a "
                + "solo game")
        String invitedUser,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The color the logged-in user plays; null in "
                + "a solo game, whose owner plays both sides")
        Color yourColor,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The time control of a timed friend game, "
                + "otherwise null: the game has no time limit")
        TimeControl timeControl,

        @Schema(requiredMode = REQUIRED, description = "Whether the game goes on, and if not, how it ended")
        GameStatus status,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The winner of a checkmate, a "
                + "resignation or a timeout, otherwise null")
        Color winner,

        @Schema(requiredMode = REQUIRED, description = "When the game last changed: started, joined, a move, or its end")
        Instant updatedAt) {

    /**
     * Builds a summary from the columns that {@link GameRepository#findSummaries} selects. A JPQL constructor
     * expression can only pass columns, so the time control comes as its two stored numbers, both null for a game
     * without a time limit.
     */
    GameSummary(UUID id, GameMode mode, String opponent, String invitedUser, Color yourColor, Integer initialSeconds,
            Integer incrementSeconds, GameStatus status, Color winner, Instant updatedAt) {
        this(id, mode, opponent, invitedUser, yourColor,
                initialSeconds == null ? null : TimeControl.ofStored(initialSeconds, incrementSeconds),
                status, winner, updatedAt);
    }
}
