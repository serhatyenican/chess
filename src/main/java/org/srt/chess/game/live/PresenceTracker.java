package org.srt.chess.game.live;

import org.srt.chess.engine.Color;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Remembers which connections belong to which player of which game, in memory (ADR 0016). It knows nothing about
 * STOMP: a connection is a session id, and each of its subscriptions to a game's topic may hold a seat.
 * <p>
 * A player counts as online while at least one of their connections holds their seat, so closing one of two tabs
 * leaves them online. The state is lost on a restart, which is fine: the browsers reconnect and subscribe again.
 * <p>
 * The methods are {@code synchronized}: they are called from several threads at once, the two maps must change
 * together, and each call is short.
 */
@Component
class PresenceTracker {

    /**
     * A player's place in a game.
     */
    record Seat(UUID gameId, Color color) {
    }

    /**
     * The seats each session holds, by subscription id.
     */
    private final Map<String, Map<String, Seat>> seatsBySession = new HashMap<>();

    /**
     * How many subscriptions hold each seat; a seat without any has no entry.
     */
    private final Map<Seat, Integer> connections = new HashMap<>();

    /**
     * Records that this subscription of this session holds the seat.
     */
    synchronized void add(String sessionId, String subscriptionId, Seat seat) {
        Seat previous = seatsBySession.computeIfAbsent(sessionId, id -> new HashMap<>()).put(subscriptionId, seat);
        if (previous != null) {
            release(previous);
        }
        connections.merge(seat, 1, Integer::sum);
    }

    /**
     * Forgets one subscription, and returns the seat it held, if any.
     */
    synchronized Optional<Seat> remove(String sessionId, String subscriptionId) {
        Map<String, Seat> seats = seatsBySession.get(sessionId);
        if (seats == null) {
            return Optional.empty();
        }
        Optional<Seat> removed = Optional.ofNullable(seats.remove(subscriptionId));
        if (seats.isEmpty()) {
            seatsBySession.remove(sessionId);
        }
        removed.ifPresent(this::release);
        return removed;
    }

    /**
     * Forgets every subscription of a closed session, and returns the games whose seats it held.
     */
    synchronized Set<UUID> removeSession(String sessionId) {
        Map<String, Seat> seats = seatsBySession.remove(sessionId);
        if (seats == null) {
            return Set.of();
        }
        seats.values().forEach(this::release);
        return seats.values().stream().map(Seat::gameId).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Returns which players of the game are online.
     */
    synchronized Presence presence(UUID gameId) {
        return new Presence(
                connections.containsKey(new Seat(gameId, Color.WHITE)),
                connections.containsKey(new Seat(gameId, Color.BLACK)));
    }

    private void release(Seat seat) {
        connections.computeIfPresent(seat, (key, count) -> count > 1 ? count - 1 : null);
    }
}
