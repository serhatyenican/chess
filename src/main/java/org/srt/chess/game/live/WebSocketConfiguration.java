package org.srt.chess.game.live;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * STOMP over a plain WebSocket at {@code /api/ws}, with the simple broker in the app's memory on {@code /topic}
 * (ADR 0016).
 * <p>
 * The endpoint keeps Spring's default origin check: only pages from our own site may connect, so another website
 * can't open a connection in a visitor's browser. Behind CloudFront this works because the browser's {@code Host} and
 * {@code Origin} are passed on to the server.
 * <p>
 * Browsers only listen. The simple broker would pass on anything a client sends to a {@code /topic} destination to
 * every subscriber, so anyone could push a made-up game to the players. Every {@code SEND} from a client is therefore
 * dropped; moves go through REST. A subscription is allowed only to the live updates of a game the connection's user
 * may see ({@link SubscriptionGuard}).
 * <p>
 * Each connection's frames are handled one at a time, in the order they arrive, so the {@link PresenceInterceptor}
 * sees a player's subscriptions in order. Heartbeats go both ways every 10 seconds; the broker closes a connection
 * that has sent nothing for three intervals, such as one from a phone that went to sleep.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
class WebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

    static final String ENDPOINT = "/api/ws";

    /**
     * How often, in milliseconds, the server sends a heartbeat, and how often it expects one from the client.
     */
    static final long[] HEARTBEAT = {10_000, 10_000};

    private final SubscriptionGuard subscriptionGuard;

    private final PresenceInterceptor presenceInterceptor;

    private final TaskScheduler messageBrokerTaskScheduler;

    /**
     * The task scheduler sends and checks the heartbeats. It is Spring's own {@code messageBrokerTaskScheduler},
     * {@code @Lazy} because it is built by the same configuration that calls this class.
     */
    WebSocketConfiguration(SubscriptionGuard subscriptionGuard, PresenceInterceptor presenceInterceptor,
            @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler messageBrokerTaskScheduler) {
        this.subscriptionGuard = subscriptionGuard;
        this.presenceInterceptor = presenceInterceptor;
        this.messageBrokerTaskScheduler = messageBrokerTaskScheduler;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint(ENDPOINT);
        registry.setPreserveReceiveOrder(true);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic")
                .setHeartbeatValue(HEARTBEAT)
                .setTaskScheduler(messageBrokerTaskScheduler);
        // Messages to one connection leave in the order they were sent, not in parallel: a later presence must not be
        // overtaken by an earlier one (see PresenceInterceptor).
        registry.setPreservePublishOrder(true);
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new RejectSendInterceptor(), subscriptionGuard, presenceInterceptor);
    }

    /**
     * Drops every {@code SEND} frame from a client before it reaches the broker. Returning {@code null} is how a
     * {@code preSend} stops a message. The client is not told: our frontend never sends, so a {@code SEND} comes from
     * someone trying something.
     */
    private static final class RejectSendInterceptor implements ChannelInterceptor {

        @Override
        public Message<?> preSend(Message<?> message, MessageChannel channel) {
            return StompHeaderAccessor.wrap(message).getCommand() == StompCommand.SEND ? null : message;
        }
    }
}
