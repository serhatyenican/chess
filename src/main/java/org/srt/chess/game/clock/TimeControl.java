package org.srt.chess.game.clock;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.stream.Collectors;

/**
 * A time control: each side starts with {@code minutes} on its clock and gets {@code incrementSeconds} added after each
 * of its moves (ADR 0018). Only the pairs in {@link #ALLOWED} may be used; the API takes an object instead of a name
 * like {@code BLITZ_3_2}, so custom times later only need {@link #isAllowed()} relaxed.
 * <p>
 * Both fields are required in a request: without {@code required = true}, a missing field would silently become 0,
 * and {@code {"minutes": 5}} would start a 5+0 game.
 *
 * @param minutes          the time each side starts with, in minutes
 * @param incrementSeconds the seconds added to a side's clock after each of its moves
 */
@Schema(description = "A time control: minutes per side, plus seconds added after each move. Only 3+2, 5+0, 10+0, "
        + "10+5 and 30+0 are accepted")
public record TimeControl(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The time each side starts with, in "
                + "minutes", example = "3")
        @JsonProperty(required = true)
        int minutes,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The seconds added to a side's clock "
                + "after each of its moves", example = "2")
        @JsonProperty(required = true)
        int incrementSeconds) {

    /**
     * The time controls a game can be started with, in the order the frontend offers them.
     */
    public static final List<TimeControl> ALLOWED = List.of(
            new TimeControl(3, 2),
            new TimeControl(5, 0),
            new TimeControl(10, 0),
            new TimeControl(10, 5),
            new TimeControl(30, 0));

    /**
     * Returns whether a game may be started with this time control.
     * <p>
     * Public for {@code org.srt.chess.game}, which checks a start request. {@code @JsonIgnore}, because Jackson and
     * springdoc would otherwise take this public {@code is} method for an {@code allowed} property of the JSON.
     */
    @JsonIgnore
    public boolean isAllowed() {
        return ALLOWED.contains(this);
    }

    /**
     * Returns the time control of a stored game, whose start time is stored in seconds.
     */
    public static TimeControl ofStored(int initialSeconds, int incrementSeconds) {
        return new TimeControl(initialSeconds / 60, incrementSeconds);
    }

    /**
     * Returns the time each side starts with, in seconds, as it is stored.
     */
    int initialSeconds() {
        return minutes * 60;
    }

    /**
     * Returns the allowed time controls as text, for error messages, e.g. {@code "3+2, 5+0, 10+0, 10+5, 30+0"}.
     */
    public static String allowedAsText() {
        return ALLOWED.stream().map(TimeControl::toString).collect(Collectors.joining(", "));
    }

    /**
     * Returns the time control as chess players write it, e.g. {@code "3+2"}.
     */
    @Override
    public String toString() {
        return minutes + "+" + incrementSeconds;
    }
}
