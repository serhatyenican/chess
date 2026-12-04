package org.srt.chess.game.invite;

import io.swagger.v3.oas.annotations.media.Schema;
import org.srt.chess.game.clock.TimeControl;

import java.time.Instant;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * A friend game that waits for the logged-in user to join it (#225, ADR 0021): only what the list of invites needs.
 * Opening the game loads the whole {@link org.srt.chess.game.GameResponse}.
 */
public record Invite(
        @Schema(requiredMode = REQUIRED, description = "The game's id, also the last part of its URL")
        UUID gameId,

        @Schema(requiredMode = REQUIRED, description = "The username of the user who started the game and invited you")
        String invitedBy,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The game's time control, or null for a game "
                + "without a time limit")
        TimeControl timeControl,

        @Schema(requiredMode = REQUIRED, description = "When the game was started")
        Instant invitedAt) {

    /**
     * Builds an invite from the columns that {@link InviteRepository#findInvites} selects. A JPQL constructor
     * expression can only pass columns, so the time control comes as its two stored numbers, both null for a game
     * without a time limit.
     */
    Invite(UUID gameId, String invitedBy, Integer initialSeconds, Integer incrementSeconds, Instant invitedAt) {
        this(gameId, invitedBy,
                initialSeconds == null ? null : TimeControl.ofStored(initialSeconds, incrementSeconds),
                invitedAt);
    }
}
