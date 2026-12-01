package org.srt.chess.security;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns Spring Security's refusals into problem details (ADR 0010, ADR 0019). They reach Spring MVC through the
 * access denied handler in {@link SecurityConfiguration}, without a controller, so this advice can't be limited to
 * some controllers.
 */
@RestControllerAdvice
class SecurityExceptionHandler {

    @ExceptionHandler
    ProblemDetail csrfRefused(CsrfException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
                "The CSRF token is missing or wrong. Send the value of the XSRF-TOKEN cookie in an X-XSRF-TOKEN "
                        + "header.");
        problem.setTitle("CSRF token refused");
        return problem;
    }

    @ExceptionHandler
    ProblemDetail accessDenied(AccessDeniedException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
        problem.setTitle("Forbidden");
        return problem;
    }
}
