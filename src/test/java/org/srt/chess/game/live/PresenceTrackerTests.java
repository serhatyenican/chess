package org.srt.chess.game.live;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.game.live.PresenceTracker.Seat;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PresenceTrackerTests {

    private static final UUID GAME = UUID.randomUUID();

    private static final UUID OTHER_GAME = UUID.randomUUID();

    private static final Seat WHITE = new Seat(GAME, Color.WHITE);

    private static final Seat BLACK = new Seat(GAME, Color.BLACK);

    private final PresenceTracker presenceTracker = new PresenceTracker();

    @Test
    void knowsNobodyAtFirst() {
        assertThat(presenceTracker.presence(GAME)).isEqualTo(new Presence(false, false));
    }

    @Test
    void showsAPlayerOnlineWhileTheyHaveAConnection() {
        presenceTracker.add("tab-1", "sub-1", WHITE);

        assertThat(presenceTracker.presence(GAME)).isEqualTo(new Presence(true, false));
    }

    @Test
    void showsBothPlayersOnTheirOwn() {
        presenceTracker.add("white-tab", "sub-1", WHITE);
        presenceTracker.add("black-tab", "sub-1", BLACK);
        presenceTracker.removeSession("white-tab");

        assertThat(presenceTracker.presence(GAME)).isEqualTo(new Presence(false, true));
    }

    @Test
    void keepsAPlayerOnlineWhenOneOfTwoTabsCloses() {
        presenceTracker.add("tab-1", "sub-1", WHITE);
        presenceTracker.add("tab-2", "sub-1", WHITE);

        presenceTracker.removeSession("tab-1");
        assertThat(presenceTracker.presence(GAME).whiteOnline()).isTrue();

        presenceTracker.removeSession("tab-2");
        assertThat(presenceTracker.presence(GAME).whiteOnline()).isFalse();
    }

    @Test
    void releasesTheSeatOfAnEndedSubscription() {
        presenceTracker.add("tab-1", "sub-1", WHITE);

        assertThat(presenceTracker.remove("tab-1", "sub-1")).contains(WHITE);
        assertThat(presenceTracker.presence(GAME).whiteOnline()).isFalse();
    }

    @Test
    void ignoresSubscriptionsAndSessionsItDoesNotKnow() {
        presenceTracker.add("tab-1", "sub-1", WHITE);

        assertThat(presenceTracker.remove("tab-1", "sub-2")).isEmpty();
        assertThat(presenceTracker.remove("tab-2", "sub-1")).isEmpty();
        assertThat(presenceTracker.removeSession("tab-2")).isEmpty();
        assertThat(presenceTracker.presence(GAME).whiteOnline()).isTrue();
    }

    @Test
    void countsASubscriptionOnceWhenItIsAddedAgain() {
        presenceTracker.add("tab-1", "sub-1", WHITE);
        presenceTracker.add("tab-1", "sub-1", WHITE);

        presenceTracker.remove("tab-1", "sub-1");
        assertThat(presenceTracker.presence(GAME).whiteOnline()).isFalse();
    }

    @Test
    void returnsTheGamesOfAClosedSession() {
        presenceTracker.add("tab-1", "sub-1", WHITE);
        presenceTracker.add("tab-1", "sub-2", new Seat(OTHER_GAME, Color.BLACK));

        assertThat(presenceTracker.removeSession("tab-1")).containsExactlyInAnyOrder(GAME, OTHER_GAME);
        assertThat(presenceTracker.presence(OTHER_GAME)).isEqualTo(new Presence(false, false));
    }

    @Test
    void keepsGamesApart() {
        presenceTracker.add("tab-1", "sub-1", WHITE);

        assertThat(presenceTracker.presence(OTHER_GAME)).isEqualTo(new Presence(false, false));
    }
}
