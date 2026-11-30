package org.srt.chess.game;

import org.springframework.http.HttpHeaders;
import org.springframework.messaging.converter.StringMessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One STOMP connection to the app under test, like one browser tab, for tests of what the server pushes (ADR 0016).
 * Messages are read as raw text, so a test can also check that something is not in them at all.
 */
final class StompTestClient implements AutoCloseable {

    /**
     * The marker the server sends to a topic until a new subscription receives it; see {@link #subscribe}.
     */
    private static final String SUBSCRIBED = "subscribed";

    private final WebSocketStompClient stompClient;

    private final ThreadPoolTaskScheduler heartbeatScheduler;

    private final SimpMessagingTemplate messagingTemplate;

    private final JsonMapper jsonMapper;

    private final StompSession session;

    private final StompHeaders connectedHeaders;

    private final CompletableFuture<StompHeaders> errorFrame = new CompletableFuture<>();

    /**
     * The WebSocket under the STOMP session, so {@link #close()} can close it without a {@code DISCONNECT} frame.
     */
    private final CompletableFuture<WebSocketSession> webSocketSession = new CompletableFuture<>();

    private StompTestClient(int port, WebSocketHttpHeaders handshakeHeaders, StompHeaders connectHeaders,
            SimpMessagingTemplate messagingTemplate, JsonMapper jsonMapper) throws Exception {
        this.messagingTemplate = messagingTemplate;
        this.jsonMapper = jsonMapper;
        heartbeatScheduler = new ThreadPoolTaskScheduler();
        heartbeatScheduler.initialize();
        stompClient = new WebSocketStompClient(new SessionCapturingClient(webSocketSession));
        stompClient.setMessageConverter(new JsonAsTextConverter());
        stompClient.setTaskScheduler(heartbeatScheduler);
        CompletableFuture<StompHeaders> connected = new CompletableFuture<>();
        try {
            session = stompClient.connectAsync(URI.create("ws://localhost:" + port + WebSocketConfiguration.ENDPOINT),
                    handshakeHeaders, connectHeaders, new StompSessionHandlerAdapter() {
                        @Override
                        public void afterConnected(StompSession session, StompHeaders headers) {
                            connected.complete(headers);
                        }

                        @Override
                        public void handleFrame(StompHeaders headers, Object payload) {
                            errorFrame.complete(headers);
                        }
                    }).get(5, TimeUnit.SECONDS);
            connectedHeaders = connected.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            close();
            throw e;
        }
    }

    /**
     * Connects without a player token, as a watcher.
     */
    static StompTestClient connect(int port, SimpMessagingTemplate messagingTemplate, JsonMapper jsonMapper)
            throws Exception {
        return new StompTestClient(port, new WebSocketHttpHeaders(), new StompHeaders(), messagingTemplate,
                jsonMapper);
    }

    /**
     * Connects with a player token in the {@code CONNECT} frame, as a player's browser does.
     */
    static StompTestClient connectWithToken(int port, String token, SimpMessagingTemplate messagingTemplate,
            JsonMapper jsonMapper) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return new StompTestClient(port, new WebSocketHttpHeaders(), connectHeaders, messagingTemplate, jsonMapper);
    }

    /**
     * Connects from a page of another website, as given by the {@code Origin} header of the WebSocket handshake.
     */
    static StompTestClient connectFrom(String origin, int port, SimpMessagingTemplate messagingTemplate,
            JsonMapper jsonMapper) throws Exception {
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.setOrigin(origin);
        return new StompTestClient(port, handshakeHeaders, new StompHeaders(), messagingTemplate, jsonMapper);
    }

    /**
     * Returns the headers of the server's {@code CONNECTED} frame.
     */
    StompHeaders connectedHeaders() {
        return connectedHeaders;
    }

    /**
     * Subscribes to a topic and waits until the subscription is active, so that no message sent right after it can
     * be missed. The simple broker sends no receipts, so the server sends a marker to the topic until it arrives.
     * Markers never reach the messages a test reads, also those meant for other subscribers of the same topic.
     */
    Subscription subscribe(String destination) throws InterruptedException {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        CountDownLatch active = new CountDownLatch(1);
        StompSession.Subscription subscription = session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return String.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                if (SUBSCRIBED.equals(payload)) {
                    active.countDown();
                } else {
                    received.add((String) payload);
                }
            }
        });
        for (int attempt = 0; attempt < 50; attempt++) {
            messagingTemplate.convertAndSend(destination, SUBSCRIBED);
            if (active.await(100, TimeUnit.MILLISECONDS)) {
                return new Subscription(subscription, received, jsonMapper);
            }
        }
        throw new AssertionError("the subscription to " + destination + " didn't become active");
    }

    void send(String destination, String payload) {
        session.send(destination, payload);
    }

    /**
     * Waits for the {@code ERROR} frame the server sends when it rejects a frame from this client.
     */
    StompHeaders errorFrame() throws InterruptedException, ExecutionException, TimeoutException {
        return errorFrame.get(5, TimeUnit.SECONDS);
    }

    /**
     * Sends a {@code DISCONNECT}, like a tab that closes its connection on purpose.
     */
    void disconnect() {
        session.disconnect();
    }

    /**
     * Closes the connection without a {@code DISCONNECT}, like a tab that is closed or loses its network.
     */
    @Override
    public void close() {
        webSocketSession.thenAccept(StompTestClient::closeQuietly);
        stompClient.stop();
        heartbeatScheduler.shutdown();
    }

    private static void closeQuietly(WebSocketSession webSocketSession) {
        try {
            if (webSocketSession.isOpen()) {
                webSocketSession.close();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The messages of one subscription, in the order they arrived.
     */
    static final class Subscription {

        private final StompSession.Subscription subscription;

        private final BlockingQueue<String> received;

        private final JsonMapper jsonMapper;

        private Subscription(StompSession.Subscription subscription, BlockingQueue<String> received,
                JsonMapper jsonMapper) {
            this.subscription = subscription;
            this.received = received;
            this.jsonMapper = jsonMapper;
        }

        /**
         * Returns the next message as raw text, waiting up to 5 seconds for it.
         */
        String next() throws InterruptedException {
            String message = received.poll(5, TimeUnit.SECONDS);
            assertThat(message).as("a message within 5 seconds").isNotNull();
            return message;
        }

        <T> T next(Class<T> type) throws InterruptedException {
            return jsonMapper.readValue(next(), type);
        }

        void unsubscribe() {
            subscription.unsubscribe();
        }
    }

    /**
     * A WebSocket client that hands out the session it opens.
     */
    private record SessionCapturingClient(CompletableFuture<WebSocketSession> session) implements WebSocketClient {

        private static final StandardWebSocketClient DELEGATE = new StandardWebSocketClient();

        @Override
        public CompletableFuture<WebSocketSession> execute(WebSocketHandler handler, String uriTemplate,
                Object... uriVariables) {
            return DELEGATE.execute(handler, uriTemplate, uriVariables).thenApply(this::capture);
        }

        @Override
        public CompletableFuture<WebSocketSession> execute(WebSocketHandler handler, WebSocketHttpHeaders headers,
                URI uri) {
            return DELEGATE.execute(handler, headers, uri).thenApply(this::capture);
        }

        private WebSocketSession capture(WebSocketSession opened) {
            session.complete(opened);
            return opened;
        }
    }

    /**
     * Reads every message as text: the server sends JSON, and the subscription markers as plain text.
     */
    private static final class JsonAsTextConverter extends StringMessageConverter {

        JsonAsTextConverter() {
            addSupportedMimeTypes(MimeTypeUtils.APPLICATION_JSON);
        }
    }
}
