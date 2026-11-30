package org.srt.chess.game;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
}
