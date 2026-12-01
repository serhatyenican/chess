package org.srt.chess.game;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.util.Random;
import java.util.random.RandomGenerator;

@Configuration(proxyBeanMethods = false)
class GameConfiguration {

    /**
     * The random source for the creator's color in a friend game. A bean, so tests can replace it and check both
     * colors without relying on luck.
     * <p>
     * {@link Random}, because it is thread-safe and one instance serves all requests; the generator of
     * {@link RandomGenerator#getDefault()} isn't. The color is no secret, so it needs no {@code SecureRandom}.
     */
    @Bean
    RandomGenerator colorRandom() {
        return new Random();
    }

    /**
     * The source of the current time for the game clocks (ADR 0018). A bean, so tests can replace it with a clock
     * they move by hand instead of waiting real seconds.
     */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
