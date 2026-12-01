package org.srt.chess.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The login session as a resource (ADR 0010, ADR 0019): {@code POST} logs in, {@code GET} says who is logged in,
 * {@code DELETE} logs out. The browser holds only the session cookie, which JavaScript can't read.
 * <p>
 * A wrong login, or a request without one, is answered with 401 by {@code SecurityExceptionHandler}.
 */
@Tag(name = "Session", description = "Log in, see who is logged in, log out")
@RestController
@RequestMapping("/api/session")
class SessionController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private final SessionLogin sessionLogin;

    SessionController(SessionLogin sessionLogin) {
        this.sessionLogin = sessionLogin;
    }

    @Operation(summary = "Log in", description = "Starts a session: the answer sets the session cookie, and a new "
            + "`XSRF-TOKEN` cookie. Needs the CSRF token, like every POST.")
    @ApiResponse(responseCode = "200", description = "The logged-in user")
    @ApiResponse(responseCode = "400", description = "A missing field, or another field in the body",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Wrong username or password; the answer doesn't say which",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The CSRF token is missing or wrong", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    UserResponse logIn(@Valid @RequestBody LogInRequest login, HttpServletRequest request,
            HttpServletResponse response) {
        return sessionLogin.logIn(login.username(), login.password(), request, response);
    }

    /**
     * Says who is logged in. Open to everyone, so the frontend can ask when it starts; without a login it answers 401.
     */
    @Operation(summary = "Who is logged in", description = "Open without login; answers 401 if nobody is logged in.")
    @ApiResponse(responseCode = "200", description = "The logged-in user")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    UserResponse get(@AuthenticationPrincipal AuthenticatedUser user) {
        if (user == null) {
            throw new InsufficientAuthenticationException("Nobody is logged in");
        }
        return user.toResponse();
    }

    @Operation(summary = "Log out", description = "Ends the session. Needs the CSRF token, like every DELETE.")
    @ApiResponse(responseCode = "204", description = "Logged out")
    @ApiResponse(responseCode = "401", description = "Nobody is logged in", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The CSRF token is missing or wrong", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logOut(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        sessionLogin.logOut(authentication, request, response);
    }
}
