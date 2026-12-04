package org.srt.chess.game.live;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.srt.chess.game.GameService;

import java.util.Optional;
import java.util.UUID;

/**
 * Lets a STOMP connection subscribe only to the live updates of a game its user may see: a player or the invited
 * user (ADR 0021), the same rule as {@code GET /api/games/{id}}. That is {@code /topic/games/{id}} and
 * {@code /topic/games/{id}/presence}; every other destination is refused, so a topic added later stays closed until
 * it is allowed here.
 * <p>
 * It runs before the broker ({@link #preSend}): a refused {@code SUBSCRIBE} is dropped, so the subscription is never
 * registered, and the client gets a STOMP {@code ERROR} frame with the reason, after which Spring closes the
 * connection, as STOMP asks. Throwing from {@code preSend} would not do it here: the connection's frames are handled
 * in order on an executor ({@code setPreserveReceiveOrder} in {@link WebSocketConfiguration}), where Spring only logs
 * the exception. So the guard sends the {@code ERROR} frame itself, through the channel to the clients.
 * <p>
 * The channel is {@code @Lazy}: it is built by the same configuration that registers this guard.
 */
@Component
class SubscriptionGuard implements ChannelInterceptor {

    private static final byte[] NO_BODY = new byte[0];

    private final GameService gameService;

    private final MessageChannel clientOutboundChannel;

    SubscriptionGuard(GameService gameService,
            @Lazy @Qualifier("clientOutboundChannel") MessageChannel clientOutboundChannel) {
        this.gameService = gameService;
        this.clientOutboundChannel = clientOutboundChannel;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        if (accessor.getCommand() != StompCommand.SUBSCRIBE) {
            return message;
        }
        Optional<String> refusal = refusal(accessor);
        if (refusal.isEmpty()) {
            return message;
        }
        refuse(accessor, refusal.get());
        // Returning null stops the frame: the broker never registers the subscription.
        return null;
    }

    /**
     * Returns why this subscription is refused, or nothing if it is allowed.
     */
    private Optional<String> refusal(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        Optional<UUID> gameId = PresenceInterceptor.gameIdOf(destination, "")
                .or(() -> PresenceInterceptor.gameIdOf(destination, GameBroadcaster.PRESENCE_SUFFIX));
        if (gameId.isEmpty()) {
            return Optional.of("No subscriptions to " + destination);
        }
        boolean allowed = PresenceInterceptor.userId(accessor)
                .map(userId -> gameService.canSee(userId, gameId.get()))
                .orElse(false);
        return allowed
                ? Optional.empty()
                : Optional.of("Only the players of game " + gameId.get() + " and its invited user may see it");
    }

    /**
     * Sends the client an {@code ERROR} frame with this reason.
     */
    private void refuse(StompHeaderAccessor subscribe, String reason) {
        StompHeaderAccessor error = StompHeaderAccessor.create(StompCommand.ERROR);
        error.setMessage(reason);
        error.setSessionId(subscribe.getSessionId());
        clientOutboundChannel.send(MessageBuilder.createMessage(NO_BODY, error.getMessageHeaders()));
    }
}
