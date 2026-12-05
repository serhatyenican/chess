package org.srt.chess.game;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.srt.chess.game.exception.GameNotFoundException;

import java.time.Instant;
import java.util.UUID;

/**
 * Ends games on time (ADR 0018). The scheduled {@link GameTimeoutJob} and a change that arrives too late in
 * {@link GameService} both end games through here, so there is one way to lose on time.
 * <p>
 * {@link #endOnTime} runs in a <em>new</em> transaction ({@code REQUIRES_NEW}), committed when it returns. A change
 * that arrives after the deadline calls it from inside {@link GameService}'s transaction and then refuses the change
 * with an exception, which rolls that transaction back. With the default propagation the ending would join that
 * transaction and be rolled back with it. It must also be its own bean: a {@code @Transactional} method called from
 * inside its own class skips the transaction proxy.
 */
@Service
class GameTimeouts {

    private final GameRepository gameRepository;

    private final ApplicationEventPublisher eventPublisher;

    GameTimeouts(GameRepository gameRepository, ApplicationEventPublisher eventPublisher) {
        this.gameRepository = gameRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Ends the game with this id on time if its running clock has reached zero at this moment, and announces the
     * change, so it is pushed once the transaction has committed (ADR 0016). Returns whether it ended the game.
     *
     * @throws GameNotFoundException if there is no such game
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    boolean endOnTime(UUID gameId, Instant now) {
        Game game = gameRepository.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        if (!game.endOnTime(now)) {
            return false;
        }
        Game saved = gameRepository.saveAndFlush(game);
        eventPublisher.publishEvent(GameChanged.of(saved, now));
        return true;
    }
}
