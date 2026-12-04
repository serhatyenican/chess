package org.srt.chess.game;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * The names of the database constraints that requests racing each other can violate, as the Flyway migrations
 * create them, and a way to recognize them in an exception. They describe the schema, so they live with the games;
 * the REST API's exception handler turns a violation into a 409.
 */
public final class GameConstraints {

    /**
     * The unique constraint on {@code (game_id, ply)}. Two moves racing each other fail on it (ADR 0011).
     */
    public static final String ONE_MOVE_PER_PLY = "moves_one_per_ply";

    /**
     * The unique constraint on {@code (game_id, color)}. Two Joins racing each other fail on it (ADR 0015).
     */
    public static final String ONE_PLAYER_PER_COLOR = "players_one_per_color";

    /**
     * The unique constraint on {@code (game_id, user_id)}. Two Joins of the same user racing each other, such as a
     * double click, may fail on it instead of on the color (ADR 0020).
     */
    public static final String ONE_SEAT_PER_USER = "players_one_seat_per_user";

    /**
     * Returns whether the exception, or one of its causes, is Hibernate's report of a violation of this constraint.
     */
    public static boolean violates(DataIntegrityViolationException exception, String constraint) {
        return Stream.<Throwable>iterate(exception, Objects::nonNull, Throwable::getCause)
                .filter(ConstraintViolationException.class::isInstance)
                .map(ConstraintViolationException.class::cast)
                .anyMatch(violation -> constraint.equals(violation.getConstraintName()));
    }

    private GameConstraints() {
    }
}
