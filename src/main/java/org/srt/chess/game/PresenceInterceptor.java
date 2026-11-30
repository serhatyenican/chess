package org.srt.chess.game;

import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tracks which players have their game open, from the STOMP frames their browsers send (ADR 0016).
 * <ul>
 *   <li>{@code CONNECT}: a player sends their token as an {@code Authorization: Bearer <token>} header of the frame;
 *   the connection keeps it. A connection without a token, or with one that matches no player, only watches.</li>
 *   <li>{@code SUBSCRIBE} to {@code /topic/games/{id}}: if the connection's token belongs to a player of that game,
 *   the subscription holds that player's seat in the {@link PresenceTracker}, and the new presence is pushed.</li>
 *   <li>{@code SUBSCRIBE} to {@code /topic/games/{id}/presence}: the current presence is pushed, so the new
 *   subscriber learns it without waiting for the next change.</li>
 *   <li>{@code UNSUBSCRIBE} and {@code DISCONNECT}: the seats are released, and the new presence is pushed. A
 *   connection that dies without a {@code DISCONNECT}, such as a phone that went to sleep, misses its heartbeats;
 *   the broker then closes it, and Spring sends a {@code DISCONNECT} on its behalf.</li>
 * </ul>
 * The frames are handled in {@link #afterMessageHandled}, once the broker has handled them: only then is a new
 * subscription registered, so a push can't overtake it. Each connection's frames are handled one at a time, in order
 * ({@code setPreserveReceiveOrder}), and this method finishes before the next frame of the same connection starts.
 * <p>
 * The presence is pushed after every change to a player's connections, also when it stays the same (one of two tabs
 * closed): that is simpler than comparing, and these changes are rare.
 * <p>
 * The {@link GameBroadcaster} is {@code @Lazy}: it needs Spring's messaging template, which is built by the same
 * configuration that registers this interceptor.
 */
@Component
class PresenceInterceptor implements ExecutorChannelInterceptor {

    private static final String TOKEN_ATTRIBUTE = PresenceInterceptor.class.getName() + ".token";

    private final GameService gameService;

    private final PresenceTracker presenceTracker;

    private final GameBroadcaster gameBroadcaster;

    PresenceInterceptor(GameService gameService, PresenceTracker presenceTracker,
            @Lazy GameBroadcaster gameBroadcaster) {
        this.gameService = gameService;
        this.presenceTracker = presenceTracker;
        this.gameBroadcaster = gameBroadcaster;
    }

    /**
     * Keeps the player token of a {@code CONNECT} frame with the connection. Runs before the frame is passed on.
     */
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (accessor.getCommand() == StompCommand.CONNECT) {
            PlayerToken.fromHeader(accessor.getFirstNativeHeader(HttpHeaders.AUTHORIZATION))
                    .ifPresent(token -> sessionAttributes(accessor).put(TOKEN_ATTRIBUTE, token));
        }
        return message;
    }

    @Override
    public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler,
            Exception ex) {
        // Several handlers receive each frame; only the broker's turn counts, and only if it succeeded.
        if (ex != null || !(handler instanceof SimpleBrokerMessageHandler)) {
            return;
        }
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        switch (accessor.getCommand()) {
            case SUBSCRIBE -> subscribed(accessor);
            case UNSUBSCRIBE -> presenceTracker.remove(accessor.getSessionId(), accessor.getSubscriptionId())
                    .ifPresent(seat -> sendPresence(seat.gameId()));
            case DISCONNECT -> presenceTracker.removeSession(accessor.getSessionId()).forEach(this::sendPresence);
            case null, default -> {
                // Heartbeats and the other frames don't change who is online.
            }
        }
    }

    private void subscribed(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        gameIdOf(destination, "").ifPresent(gameId -> token(accessor)
                .flatMap(token -> gameService.colorOf(gameId, token))
                .ifPresent(color -> {
                    presenceTracker.add(accessor.getSessionId(), accessor.getSubscriptionId(),
                            new PresenceTracker.Seat(gameId, color));
                    sendPresence(gameId);
                }));
        gameIdOf(destination, GameBroadcaster.PRESENCE_SUFFIX).ifPresent(this::sendPresence);
    }

    /**
     * Reads the game's presence and sends it in one step, under this object's lock. Presence messages carry no
     * version, so the last one to arrive wins. Without the lock, two players' connections, handled on two threads,
     * could each read the presence and then send it in the other order, and an older presence would win. Sending in
     * order is not enough on its own: the broker also keeps the order per connection ({@code setPreservePublishOrder}
     * in {@link WebSocketConfiguration}). Calls are rare and short, so one lock for all games is fine.
     */
    private synchronized void sendPresence(UUID gameId) {
        gameBroadcaster.sendPresence(gameId, presenceTracker.presence(gameId));
    }

    /**
     * Reads the game id from a destination {@code /topic/games/{id}<suffix>}; nothing for any other destination.
     */
    static Optional<UUID> gameIdOf(String destination, String suffix) {
        String prefix = GameBroadcaster.TOPIC_PREFIX;
        if (destination == null || destination.length() < prefix.length() + suffix.length()
                || !destination.startsWith(prefix) || !destination.endsWith(suffix)) {
            return Optional.empty();
        }
        String id = destination.substring(prefix.length(), destination.length() - suffix.length());
        try {
            return Optional.of(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Optional<PlayerToken> token(StompHeaderAccessor accessor) {
        return Optional.ofNullable((PlayerToken) sessionAttributes(accessor).get(TOKEN_ATTRIBUTE));
    }

    private static Map<String, Object> sessionAttributes(StompHeaderAccessor accessor) {
        Map<String, Object> attributes = accessor.getSessionAttributes();
        if (attributes == null) {
            throw new IllegalStateException("A STOMP frame without session attributes");
        }
        return attributes;
    }
}
