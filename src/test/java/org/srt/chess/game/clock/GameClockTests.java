package org.srt.chess.game.clock;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The clock arithmetic of a timed game (ADR 0018), without Spring or a database.
 */
class GameClockTests {

    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");

    private final GameClock clock = GameClock.start(new TimeControl(3, 2));

    @Test
    void startsFullAndStopped() {
        assertThat(clock.timeLeftMs(Color.WHITE, Color.WHITE, START.plusSeconds(60))).isEqualTo(180_000);
        assertThat(clock.timeLeftMs(Color.BLACK, Color.WHITE, START.plusSeconds(60))).isEqualTo(180_000);
        assertThat(clock.running(Color.WHITE)).isEmpty();
        assertThat(clock.deadline()).isEmpty();
    }

    @Test
    void whitesFirstMoveOnlyStartsBlacksClock() {
        // However long White thinks about the first move, it costs nothing and gains no increment.
        clock.afterMove(Color.WHITE, START.plusSeconds(30));

        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, START.plusSeconds(30))).isEqualTo(180_000);
        assertThat(clock.running(Color.BLACK)).contains(Color.BLACK);
        assertThat(clock.deadline()).contains(START.plusSeconds(30 + 180));
    }

    @Test
    void chargesTheMoverTheTimeTheyThoughtAndAddsTheIncrement() {
        clock.afterMove(Color.WHITE, START);

        clock.afterMove(Color.BLACK, START.plusSeconds(7));

        assertThat(clock.timeLeftMs(Color.BLACK, Color.WHITE, START.plusSeconds(7))).isEqualTo(180_000 - 7_000 + 2_000);
    }

    @Test
    void startsTheOpponentsClockWithADeadlineAtTheirTimeLeft() {
        clock.afterMove(Color.WHITE, START);
        clock.afterMove(Color.BLACK, START.plusSeconds(7));

        clock.afterMove(Color.WHITE, START.plusSeconds(17));

        // White: 180 - 10 + 2 = 172 s. Black's clock now runs with 175 s from the moment of White's move.
        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, START.plusSeconds(17))).isEqualTo(172_000);
        assertThat(clock.running(Color.BLACK)).contains(Color.BLACK);
        assertThat(clock.deadline()).contains(START.plusSeconds(17 + 175));
    }

    @Test
    void onlyTheRunningSidesTimeGoesDown() {
        clock.afterMove(Color.WHITE, START);

        Instant later = START.plusMillis(4_250);
        assertThat(clock.timeLeftMs(Color.BLACK, Color.BLACK, later)).isEqualTo(175_750);
        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, later)).isEqualTo(180_000);
    }

    @Test
    void neverShowsATimeBelowZero() {
        clock.afterMove(Color.WHITE, START);

        assertThat(clock.timeLeftMs(Color.BLACK, Color.BLACK, START.plusSeconds(500))).isZero();
    }

    @Test
    void neverGivesTimeBackWhenTheServersClockStepsBack() {
        clock.afterMove(Color.WHITE, START);
        clock.afterMove(Color.BLACK, START.plusSeconds(7));

        // White moves at a moment before their turn started, as after a correction of the server's time.
        Instant earlier = START.plusSeconds(5);
        assertThat(clock.timeLeftMs(Color.WHITE, Color.WHITE, earlier)).isEqualTo(180_000);
        clock.afterMove(Color.WHITE, earlier);

        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, earlier)).as("only the increment").isEqualTo(182_000);
    }

    @Test
    void stopChargesTheRunningSideAndStopsTheClocks() {
        clock.afterMove(Color.WHITE, START);

        clock.stop(Color.BLACK, START.plusSeconds(12));

        assertThat(clock.running(Color.BLACK)).isEmpty();
        assertThat(clock.deadline()).isEmpty();
        // The time left stays as it was at the end, however much later the game is looked at.
        assertThat(clock.timeLeftMs(Color.BLACK, Color.BLACK, START.plusSeconds(100))).isEqualTo(168_000);
        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, START.plusSeconds(100))).isEqualTo(180_000);
    }

    @Test
    void stopBeforeTheFirstMoveChangesNothing() {
        clock.stop(Color.WHITE, START.plusSeconds(12));

        assertThat(clock.timeLeftMs(Color.WHITE, Color.WHITE, START.plusSeconds(12))).isEqualTo(180_000);
        assertThat(clock.running(Color.WHITE)).isEmpty();
    }
}
