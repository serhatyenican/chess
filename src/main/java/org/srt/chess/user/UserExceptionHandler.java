package org.srt.chess.user;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * Turns the account errors into problem details (ADR 0010). Like the game's handler, it applies only to the controllers
 * of its own package, so the two don't compete for {@link DataIntegrityViolationException}.
 */
@RestControllerAdvice(basePackageClasses = UserExceptionHandler.class)
class UserExceptionHandler {

    /**
     * The unique index on {@code lower(username)}. Two sign-ups with the same name racing each other fail on it.
     */
    static final String USERNAME_UNIQUE = "users_username_unique";

    private static final String TITLE = "Username taken";

    @ExceptionHandler
    ProblemDetail usernameTaken(UsernameTakenException exception) {
        return problem(exception.getMessage());
    }

    /**
     * The second of two racing sign-ups with the same name. Any other constraint violation is our own bug, so it is
     * rethrown and stays a 500.
     */
    @ExceptionHandler
    ProblemDetail constraintViolated(DataIntegrityViolationException exception) {
        if (!violatesUsernameUnique(exception)) {
            throw exception;
        }
        return problem("The username is taken");
    }

    /**
     * Returns whether the exception, or one of its causes, is Hibernate's report of a violation of the unique index on
     * the username.
     */
    static boolean violatesUsernameUnique(DataIntegrityViolationException exception) {
        return Stream.<Throwable>iterate(exception, Objects::nonNull, Throwable::getCause)
                .filter(ConstraintViolationException.class::isInstance)
                .map(ConstraintViolationException.class::cast)
                .anyMatch(violation -> USERNAME_UNIQUE.equals(violation.getConstraintName()));
    }

    private static ProblemDetail problem(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
        problem.setTitle(TITLE);
        return problem;
    }
}
