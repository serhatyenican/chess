package org.srt.chess.game.live;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PresenceInterceptorTests {

    private static final UUID ID = UUID.fromString("41052abf-657d-4047-8741-e41cc9c17a9a");

    @Test
    void readsTheGameIdOfAGameTopic() {
        assertThat(PresenceInterceptor.gameIdOf("/topic/games/" + ID, "")).contains(ID);
    }

    @Test
    void readsTheGameIdOfAPresenceTopic() {
        assertThat(PresenceInterceptor.gameIdOf("/topic/games/" + ID + "/presence", "/presence")).contains(ID);
    }

    @Test
    void tellsTheTwoTopicsApart() {
        assertThat(PresenceInterceptor.gameIdOf("/topic/games/" + ID + "/presence", "")).isEmpty();
        assertThat(PresenceInterceptor.gameIdOf("/topic/games/" + ID, "/presence")).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "/topic/games/", "/topic/games/presence", "/topic/games/not-a-uuid", "/topic/other"})
    void readsNoGameIdFromAnyOtherDestination(String destination) {
        assertThat(PresenceInterceptor.gameIdOf(destination, "")).isEmpty();
        assertThat(PresenceInterceptor.gameIdOf(destination, "/presence")).isEmpty();
    }
}
