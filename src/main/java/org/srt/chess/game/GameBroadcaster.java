package org.srt.chess.game;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends every changed game to its STOMP topic, {@code /topic/games/{id}}, where its players and watchers subscribe
 * (ADR 0016).
 * <p>
 * A {@code @TransactionalEventListener} runs after the transaction that published the event has committed, so nobody
 * is told about a change that is then rolled back, and a rejected request sends nothing. This keeps
 * {@link GameService} free of messaging: it only publishes a {@link GameChanged}.
 */
@Component
class GameBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    GameBroadcaster(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    static String topic(GameResponse game) {
        return "/topic/games/" + game.id();
    }

    @TransactionalEventListener
    void send(GameChanged event) {
        messagingTemplate.convertAndSend(topic(event.game()), event.game());
    }
}
