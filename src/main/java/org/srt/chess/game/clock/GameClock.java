package org.srt.chess.game.clock;

import jakarta.persistence.Embeddable;
import org.srt.chess.engine.Color;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * The clocks of a timed game, stored in the game's own row (ADR 0018). A game without a time limit has none: when all
 * these columns are null, Hibernate leaves {@link org.srt.chess.game.Game}'s field null.
 * <p>
 * The time left is stored as it was <em>at the start of the current turn</em>; the running side's time left right now
 * is computed from {@code turnStartedAt}. So the row only changes on a move or when the game ends, and every clock
 * change raises the game's version and is pushed like any change (ADR 0016).
 * <p>
 * The running clock is always the one of the side to move, which the position knows. So the methods take that side
 * instead of storing it a second time.
 */
@Embeddable
public class GameClock {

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
     * Returns the current time from this clock, cut to milliseconds: the clocks count in milliseconds, and the
     * database keeps only microseconds, so a finer time would read back a little different from what was computed.
     */
    public static Instant now(Clock clock) {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /**
     * Returns the clocks of a new game with this time control: both sides have the full time, and no clock runs yet,
     * because the first one only starts after White's first move.
     */
    public static GameClock start(TimeControl timeControl) {
        return new GameClock(timeControl);
    }

    /**
     * Hands the running clock to the opponent after the mover's move.
     * <p>
     * White's first move only starts Black's clock: White hasn't used any time and gets no increment. Every later
     * move charges the mover the time since their turn started, adds the increment, and starts the opponent's clock.
     */
    public void afterMove(Color mover, Instant now) {
        if (isRunning()) {
            setTimeLeftMs(mover, runningTimeLeftMs(mover, now) + incrementSeconds * 1000L);
        }
        Color opponent = mover.opposite();
        turnStartedAt = now;
        clockDeadline = now.plusMillis(storedTimeLeftMs(opponent));
    }

    /**
     * Stops the clocks when the game ends: the running side is charged the time it has used, and no clock runs any
     * more. Does nothing if no clock runs.
     */
    public void stop(Color running, Instant now) {
        if (!isRunning()) {
            return;
        }
        setTimeLeftMs(running, runningTimeLeftMs(running, now));
        turnStartedAt = null;
        clockDeadline = null;
    }

    public TimeControl timeControl() {
        return TimeControl.ofStored(initialSeconds, incrementSeconds);
    }

    /**
     * Returns this side's time left at this moment, in milliseconds. Only the running side's time goes down; it never
     * goes below zero.
     *
     * @param sideToMove the side to move, whose clock runs if any does
     */
    public long timeLeftMs(Color color, Color sideToMove, Instant now) {
        return isRunning() && color == sideToMove ? runningTimeLeftMs(color, now) : storedTimeLeftMs(color);
    }

    /**
     * Returns the side whose clock runs: the side to move, once White has made the first move and until the game
     * ends.
     */
    public Optional<Color> running(Color sideToMove) {
        return isRunning() ? Optional.of(sideToMove) : Optional.empty();
    }

    /**
     * Returns whether the running clock has reached zero at this moment. A stopped clock never has.
     */
    public boolean hasRunOut(Instant now) {
        return clockDeadline != null && !now.isBefore(clockDeadline);
    }

    /**
     * Returns when the running clock reaches zero, if one runs.
     */
    public Optional<Instant> deadline() {
        return Optional.ofNullable(clockDeadline);
    }

    private boolean isRunning() {
        return turnStartedAt != null;
    }

    /**
     * Returns the time left of the side whose clock runs, at this moment: never below zero.
     */
    private long runningTimeLeftMs(Color running, Instant now) {
        return Math.max(0, storedTimeLeftMs(running) - elapsedMs(now));
    }

    /**
     * Returns the time since the running clock started. Never negative: the server's clock is wall-clock time, which
     * can step back a little when it is corrected, and a clock must not run backwards and give time back.
     */
    private long elapsedMs(Instant now) {
        return Math.max(0, Duration.between(turnStartedAt, now).toMillis());
    }

    private long storedTimeLeftMs(Color color) {
        return switch (color) {
            case WHITE -> whiteTimeLeftMs;
            case BLACK -> blackTimeLeftMs;
        };
    }

    private void setTimeLeftMs(Color color, long timeLeftMs) {
        switch (color) {
            case WHITE -> whiteTimeLeftMs = timeLeftMs;
            case BLACK -> blackTimeLeftMs = timeLeftMs;
        }
    }
}
