package org.srt.chess.security;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

/**
 * Turns Spring Security's refusals into problem details (ADR 0010, ADR 0019). Most of them reach Spring MVC through
 * the handlers in {@link SecurityConfiguration}, without a controller, so this advice can't be limited to some
 * controllers.
 */
@RestControllerAdvice
class SecurityExceptionHandler {

    /**
     * The problem type of a request without login, or one whose session has ended (RFC 9457). The frontend checks it
     * to tell an ended login from other 401 answers, such as a game request without a player token (ADR 0015), so it
     * stays fixed even if the title's wording changes. A relative URI; nothing is served there.
     */
    static final URI NOT_LOGGED_IN = URI.create("/problems/not-logged-in");

    /**
     * A wrong username or password. The same answer for both, so nobody learns which usernames exist.
     */
    @ExceptionHandler
    ProblemDetail wrongLogin(BadCredentialsException exception) {
        return problem(HttpStatus.UNAUTHORIZED, "Login failed", "Wrong username or password.");
    }

    /**
     * A request without login (or one whose session has ended) to anything but the open endpoints.
     */
    @ExceptionHandler
    ProblemDetail notLoggedIn(AuthenticationException exception) {
        ProblemDetail problem = problem(HttpStatus.UNAUTHORIZED, "Not logged in", "Log in first.");
        problem.setType(NOT_LOGGED_IN);
        return problem;
    }

    @ExceptionHandler
    ProblemDetail csrfRefused(CsrfException exception) {
        return problem(HttpStatus.FORBIDDEN, "CSRF token refused", "The CSRF token is missing or wrong. Send the "
                + "value of the XSRF-TOKEN cookie in an X-XSRF-TOKEN header.");
    }

    @ExceptionHandler
    ProblemDetail accessDenied(AccessDeniedException exception) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden", exception.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }
}
