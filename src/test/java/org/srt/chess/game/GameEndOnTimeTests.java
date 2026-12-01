package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.srt.chess.user.TestUsers.user;

/**
 * Ending a game when the running clock reaches zero (ADR 0018). Without a database.
 */
class GameEndOnTimeTests {

    private final User owner = user("owner");

    private final User whiteUser = user("white");

    private final User blackUser = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    /**
     * When Black's clock, started by White's first move at {@link #NOW}, reaches zero in a 3+2 game.
     */
    private static final Instant BLACKS_DEADLINE = NOW.plusSeconds(180);

    private final PlayerToken white = PlayerToken.generate();
    private final PlayerToken black = PlayerToken.generate();

    @Test
    void endsTheGameWhenTheRunningClockReachesZero() {
        Game game = timedGameAfterWhitesFirstMove();

        assertThat(game.endOnTime(BLACKS_DEADLINE)).isTrue();

        assertThat(game.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(game.winner()).contains(Color.WHITE);
        GameClock clock = game.clock().orElseThrow();
        assertThat(clock.running(Color.BLACK)).as("the clocks stop").isEmpty();
        assertThat(clock.timeLeftMs(Color.BLACK, Color.BLACK, BLACKS_DEADLINE.plusSeconds(60))).isZero();
        assertThat(clock.timeLeftMs(Color.WHITE, Color.BLACK, BLACKS_DEADLINE.plusSeconds(60))).isEqualTo(180_000);
    }

    @Test
    void endsTheGameLaterThanTheDeadlineToo() {
        Game game = timedGameAfterWhitesFirstMove();

        assertThat(game.endOnTime(BLACKS_DEADLINE.plusSeconds(30))).isTrue();

        assertThat(game.status()).isEqualTo(GameStatus.TIMEOUT);
        assertThat(game.clock().orElseThrow().timeLeftMs(Color.BLACK, Color.BLACK, BLACKS_DEADLINE)).isZero();
    }

    @Test
    void letsTheGameGoOnBeforeTheDeadline() {
        Game game = timedGameAfterWhitesFirstMove();

        assertThat(game.isOutOfTime(BLACKS_DEADLINE.minusMillis(1))).isFalse();
        assertThat(game.endOnTime(BLACKS_DEADLINE.minusMillis(1))).isFalse();

        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.winner()).isEmpty();
    }

    @Test
    void neverEndsAGameBeforeWhitesFirstMove() {
        Game game = friendGameWithBothPlayers(Game.startFriendGame(new TimeControl(3, 2)));

        assertThat(game.endOnTime(NOW.plusSeconds(3600))).isFalse();

        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void neverEndsAGameWithoutATimeLimit() {
        Game game = friendGameWithBothPlayers(Game.startFriendGame());
        game.play(Move.of("e2e4"), Optional.of(white), NOW);

        assertThat(game.isOutOfTime(NOW.plusSeconds(3600))).isFalse();
        assertThat(game.endOnTime(NOW.plusSeconds(3600))).isFalse();
    }

    @Test
    void leavesAGameThatHasEndedAsItIs() {
        Game game = timedGameAfterWhitesFirstMove();
        game.resign(Optional.of(black), NOW.plusSeconds(10));

        assertThat(game.endOnTime(BLACKS_DEADLINE)).isFalse();

        assertThat(game.status()).isEqualTo(GameStatus.RESIGNED);
    }

    @Test
    void makesTheSideToMoveLose() {
        Game game = timedGameAfterWhitesFirstMove();
        game.play(Move.of("e7e5"), Optional.of(black), NOW.plusSeconds(5));
        // White's clock now runs with 180 s from NOW + 5 s.

        assertThat(game.endOnTime(NOW.plusSeconds(185))).isTrue();

        assertThat(game.winner()).contains(Color.BLACK);
    }

    @Test
    void removesAnOpenDrawOffer() {
        Game game = timedGameAfterWhitesFirstMove();
        game.offerDraw(Optional.of(white));

        game.endOnTime(BLACKS_DEADLINE);

        assertThat(game.drawOfferedBy()).isEmpty();
    }

    private Game timedGameAfterWhitesFirstMove() {
        Game game = friendGameWithBothPlayers(Game.startFriendGame(new TimeControl(3, 2)));
        game.play(Move.of("e2e4"), Optional.of(white), NOW);
        return game;
    }

    private Game friendGameWithBothPlayers(Game game) {
        game.addPlayer(whiteUser, Color.WHITE, white.hash());
        game.addPlayer(blackUser, Color.BLACK, black.hash());
        return game;
    }
}
