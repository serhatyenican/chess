package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;

/**
 * The job that ends games on time (ADR 0018), with its repository and {@link GameTimeouts} mocked, so a test can make
 * single games fail.
 */
class GameTimeoutJobTests {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00.123Z");

    private final GameRepository gameRepository = mock(GameRepository.class);

    private final GameTimeouts gameTimeouts = mock(GameTimeouts.class);

    private final GameTimeoutJob job =
            new GameTimeoutJob(gameRepository, gameTimeouts, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void endsEveryGameWhoseClockHasRunOut() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        given(gameRepository.findIdsOutOfTime(NOW)).willReturn(List.of(first, second));

        job.endGamesOutOfTime();

        then(gameTimeouts).should().endOnTime(first, NOW);
        then(gameTimeouts).should().endOnTime(second, NOW);
    }

    @Test
    void goesOnWithTheOtherGamesWhenOneFails() {
        UUID changedByAMove = UUID.randomUUID();
        UUID broken = UUID.randomUUID();
        UUID due = UUID.randomUUID();
        given(gameRepository.findIdsOutOfTime(NOW)).willReturn(List.of(changedByAMove, broken, due));
        willThrow(new ObjectOptimisticLockingFailureException(Game.class, changedByAMove))
                .given(gameTimeouts).endOnTime(changedByAMove, NOW);
        willThrow(new IllegalStateException("a bug")).given(gameTimeouts).endOnTime(broken, NOW);

        job.endGamesOutOfTime();

        then(gameTimeouts).should().endOnTime(due, NOW);
    }
}
