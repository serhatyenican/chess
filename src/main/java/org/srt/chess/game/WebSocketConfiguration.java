package org.srt.chess.game;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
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
 * rejected; moves go through REST.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
class WebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

    static final String ENDPOINT = "/api/ws";

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint(ENDPOINT);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new RejectSendInterceptor());
    }

    /**
     * Stops every {@code SEND} frame from a client before it reaches the broker. The client gets an {@code ERROR}
     * frame.
     */
    private static final class RejectSendInterceptor implements ChannelInterceptor {

        @Override
        public Message<?> preSend(Message<?> message, MessageChannel channel) {
            if (StompHeaderAccessor.wrap(message).getCommand() == StompCommand.SEND) {
                throw new MessageDeliveryException(message, "Clients can't send messages; moves go through REST");
            }
            return message;
        }
    }
}
