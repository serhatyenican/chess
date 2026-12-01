package org.srt.chess.game;

import jakarta.persistence.Embeddable;
import org.srt.chess.engine.Color;

import java.time.Instant;

/**
 * The clocks of a timed game, stored in the game's own row (ADR 0018). A game without a time limit has none: when all
 * these columns are null, Hibernate leaves {@link Game}'s field null.
 * <p>
 * The time left is stored as it was <em>at the start of the current turn</em>; the running side's time left right now
 * is computed from {@code turnStartedAt}. So the row only changes on a move or when the game ends, and every clock
 * change raises the game's version and is pushed like any change (ADR 0016).
 * <p>
 * So far the clocks only start full and stopped; moves don't run them yet.
 */
@Embeddable
class GameClock {

    private int initialSeconds;

    private int incrementSeconds;

    private long whiteTimeLeftMs;

    private long blackTimeLeftMs;

    // When the running clock started, and when it reaches zero. Both null while no clock runs: before White's first
    // move, and after the game has ended.
    private Instant turnStartedAt;

    private Instant clockDeadline;

    protected GameClock() {
        // for JPA
    }

    private GameClock(TimeControl timeControl) {
        this.initialSeconds = timeControl.initialSeconds();
        this.incrementSeconds = timeControl.incrementSeconds();
        this.whiteTimeLeftMs = initialSeconds * 1000L;
        this.blackTimeLeftMs = initialSeconds * 1000L;
    }

    /**
     * Returns the clocks of a new game with this time control: both sides have the full time, and no clock runs yet,
     * because the first one only starts after White's first move.
     */
    static GameClock start(TimeControl timeControl) {
        return new GameClock(timeControl);
    }

    TimeControl timeControl() {
        return new TimeControl(initialSeconds / 60, incrementSeconds);
    }

    /**
     * Returns this side's time left, in milliseconds.
     */
    long timeLeftMs(Color color) {
        return switch (color) {
            case WHITE -> whiteTimeLeftMs;
            case BLACK -> blackTimeLeftMs;
        };
    }
}
