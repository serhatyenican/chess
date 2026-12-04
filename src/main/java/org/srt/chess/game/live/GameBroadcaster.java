package org.srt.chess.game.live;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.srt.chess.game.GameChanged;

import java.util.UUID;

/**
 * Sends every changed game to its STOMP topic, {@code /topic/games/{id}}, where its players and its invited user may
 * subscribe ({@link SubscriptionGuard}), and which players are online to {@code /topic/games/{id}/presence} (ADR 0016).
 * <p>
 * A {@code @TransactionalEventListener} runs after the transaction that published the event has committed, so nobody
 * is told about a change that is then rolled back, and a rejected request sends nothing. This keeps
 * {@link org.srt.chess.game.GameService} free of messaging: it only publishes a {@link GameChanged}.
 */
@Component
public class GameBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    GameBroadcaster(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    static final String TOPIC_PREFIX = "/topic/games/";

    static final String PRESENCE_SUFFIX = "/presence";

    public static String topic(UUID gameId) {
        return TOPIC_PREFIX + gameId;
    }

    static String presenceTopic(UUID gameId) {
        return topic(gameId) + PRESENCE_SUFFIX;
    }

    @TransactionalEventListener
    void send(GameChanged event) {
        messagingTemplate.convertAndSend(topic(event.game().id()), event.game());
    }

    void sendPresence(UUID gameId, Presence presence) {
        messagingTemplate.convertAndSend(presenceTopic(gameId), presence);
    }
}
