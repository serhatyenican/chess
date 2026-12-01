package org.srt.chess;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} methods, such as the job that ends games on time (ADR 0018), unless
 * {@code chess.scheduling.enabled} is false.
 * <p>
 * The tests turn it off ({@code src/test/resources/config/application.yaml}): Spring keeps several test contexts alive
 * at once, each with its own scheduler, and a job in one context would end games that another context's test created
 * with a hand-moved clock. The tests call the job's method directly instead.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "chess.scheduling.enabled", matchIfMissing = true)
class SchedulingConfiguration {
}
