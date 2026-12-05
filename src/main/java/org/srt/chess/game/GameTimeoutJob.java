package org.srt.chess.game;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.srt.chess.game.clock.GameClock;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Ends the games whose running clock has reached zero, every second, even if nobody sends a request (ADR 0018). The
 * deadline is in the database, so this also works after a restart of the server.
 * <p>
 * Each game ends in its own transaction ({@link GameTimeouts#endOnTime}), so one game that fails doesn't keep the
 * others from ending in the same run. A game that a move changed at the same moment fails the version check; the
 * next run looks again, and if the move came in time, the game isn't due any more.
 * <p>
 * The schedule only runs where scheduling is on ({@code chess.scheduling.enabled}, see
 * {@code SchedulingConfiguration}); tests call {@link #endGamesOutOfTime()} directly.
 */
@Component
class GameTimeoutJob {

    private static final Logger log = LoggerFactory.getLogger(GameTimeoutJob.class);

    private final GameRepository gameRepository;

    private final GameTimeouts gameTimeouts;

    private final Clock clock;

    GameTimeoutJob(GameRepository gameRepository, GameTimeouts gameTimeouts, Clock clock) {
        this.gameRepository = gameRepository;
        this.gameTimeouts = gameTimeouts;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.SECONDS)
    void endGamesOutOfTime() {
        Instant now = GameClock.now(clock);
        gameRepository.findIdsOutOfTime(now).forEach(gameId -> endOnTime(gameId, now));
    }

    private void endOnTime(UUID gameId, Instant now) {
        try {
            gameTimeouts.endOnTime(gameId, now);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.debug("Game {} changed while ending it on time; the next run looks again", gameId);
        } catch (RuntimeException e) {
            log.warn("Could not end game {} on time; the next run tries again", gameId, e);
        }
    }
}
