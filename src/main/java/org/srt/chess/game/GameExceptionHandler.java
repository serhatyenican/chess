package org.srt.chess.game;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * Turns the game exceptions into problem details (ADR 0010), so that the service and its exceptions know nothing
 * about HTTP. All rules from an error to an HTTP status live here.
 * <p>
 * Spring MVC's own errors, such as an id that is not a UUID or a blank move (400), become problem details by
 * themselves, because {@code spring.mvc.problemdetails.enabled} is on.
 * <p>
 * It applies only to the controllers of the game package. Otherwise it would also catch the accounts' constraint
 * violations, and rethrow them as a 500 before their own handler could answer.
 */
@RestControllerAdvice(basePackageClasses = GameExceptionHandler.class)
class GameExceptionHandler {

    /**
     * The unique constraint on {@code (game_id, ply)}. Two moves racing each other fail on it (ADR 0011).
     */
    static final String ONE_MOVE_PER_PLY = "moves_one_per_ply";

    /**
     * The unique constraint on {@code (game_id, color)}. Two Joins racing each other fail on it (ADR 0015).
     */
    static final String ONE_PLAYER_PER_COLOR = "players_one_per_color";

    /**
     * The unique constraint on {@code (game_id, user_id)}. Two Joins of the same user racing each other, such as a
     * double click, may fail on it instead of on the color (ADR 0020).
     */
    static final String ONE_SEAT_PER_USER = "players_one_seat_per_user";

    private static final String CHANGED_BY_ANOTHER_REQUEST =
            "The game was changed by another request. Load it again and retry.";

    @ExceptionHandler
    ProblemDetail gameNotFound(GameNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "Game not found", exception.getMessage());
    }

    @ExceptionHandler
    ProblemDetail moveNotFound(MoveNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "Move not found", exception.getMessage());
    }

    @ExceptionHandler
    ProblemDetail invalidMove(InvalidMoveException exception) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid move", exception.getMessage());
    }

    @ExceptionHandler
    ProblemDetail invalidTimeControl(InvalidTimeControlException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.title(), exception.getMessage());
    }

    /**
     * A well-formed request that the rules don't allow: an illegal move, or a status change they don't allow.
     */
    @ExceptionHandler({IllegalMoveException.class, StatusChangeNotAllowedException.class})
    ProblemDetail unprocessable(TitledException exception) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, exception.title(), exception.getMessage());
    }

    /**
     * A friend game changed without a player's token. A 401 must say how to authenticate, hence
     * {@code WWW-Authenticate: Bearer} (RFC 9110).
     */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> notAPlayer(NotAPlayerException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(HttpStatus.UNAUTHORIZED, exception.title(), exception.getMessage()));
    }

    /**
     * A player of a friend game, but not the one who may move now.
     */
    @ExceptionHandler
    ProblemDetail notYourTurn(NotYourTurnException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.title(), exception.getMessage());
    }

    /**
     * A change the game's state doesn't allow yet or at all: joining a game without a free seat, moving before the
     * opponent has joined, a draw offer that doesn't fit the open one, or taking back a move that can't be.
     */
    @ExceptionHandler({JoinNotAllowedException.class, WaitingForOpponentException.class, DrawOfferException.class,
            UndoNotAllowedException.class})
    ProblemDetail conflict(TitledException exception) {
        return problem(HttpStatus.CONFLICT, exception.title(), exception.getMessage());
    }

    @ExceptionHandler
    ProblemDetail gameOver(GameOverException exception) {
        return problem(HttpStatus.CONFLICT, "Game over", exception.getMessage());
    }

    /**
     * A move racing a change without a new move, such as leaving the game: the version check fails (ADR 0011).
     */
    @ExceptionHandler
    ProblemDetail changedByAnotherRequest(ObjectOptimisticLockingFailureException exception) {
        return problem(HttpStatus.CONFLICT, "Conflict", CHANGED_BY_ANOTHER_REQUEST);
    }

    /**
     * Two moves racing each other fail on the unique ply, and two Joins on the unique color or, for the same user, on
     * the unique seat. Any other constraint violation is our own bug, so it is rethrown and stays a 500 instead of
     * looking like a harmless conflict.
     */
    @ExceptionHandler
    ProblemDetail constraintViolated(DataIntegrityViolationException exception) {
        if (Stream.of(ONE_MOVE_PER_PLY, ONE_PLAYER_PER_COLOR, ONE_SEAT_PER_USER)
                .noneMatch(constraint -> violates(exception, constraint))) {
            throw exception;
        }
        return problem(HttpStatus.CONFLICT, "Conflict", CHANGED_BY_ANOTHER_REQUEST);
    }

    /**
     * Returns whether the exception, or one of its causes, is Hibernate's report of a violation of this constraint.
     */
    static boolean violates(DataIntegrityViolationException exception, String constraint) {
        return Stream.<Throwable>iterate(exception, Objects::nonNull, Throwable::getCause)
                .filter(ConstraintViolationException.class::isInstance)
                .map(ConstraintViolationException.class::cast)
                .anyMatch(violation -> constraint.equals(violation.getConstraintName()));
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
