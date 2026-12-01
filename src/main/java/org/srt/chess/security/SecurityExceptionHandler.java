package org.srt.chess.security;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns Spring Security's refusals into problem details (ADR 0010, ADR 0019). Most of them reach Spring MVC through
 * the handlers in {@link SecurityConfiguration}, without a controller, so this advice can't be limited to some
 * controllers.
 */
@RestControllerAdvice
class SecurityExceptionHandler {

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
        return problem(HttpStatus.UNAUTHORIZED, "Not logged in", "Log in first.");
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
