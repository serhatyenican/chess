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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The user resource (ADR 0019). Signing up creates a user and logs them in; logging in later is the session resource
 * ({@link SessionController}).
 * <p>
 * There is no {@code GET /api/users/{id}} yet, so the 201 has no {@code Location} header.
 */
@Tag(name = "Users", description = "Sign up")
@RestController
@RequestMapping("/api/users")
class UserController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private final UserService userService;
    private final SessionLogin sessionLogin;

    UserController(UserService userService, SessionLogin sessionLogin) {
        this.userService = userService;
        this.sessionLogin = sessionLogin;
    }

    /**
     * Creates an account, logs it in, and answers 201 with it. The errors:
     * <ul>
     *   <li>400: the username or password breaks the rules, or the body has another field</li>
     *   <li>403: the CSRF token is missing or wrong</li>
     *   <li>409: an account has this username, in any letter case</li>
     * </ul>
     */
    @Operation(summary = "Sign up", description = "Creates an account and logs it in: the answer sets the session "
            + "cookie, and a new `XSRF-TOKEN` cookie. Needs the CSRF token, like every POST: the value of the "
            + "`XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header.")
    @ApiResponse(responseCode = "201", description = "The new account, now logged in")
    @ApiResponse(responseCode = "400", description = "The username or password breaks the rules, or the body has "
            + "another field", content = @Content(mediaType = PROBLEM_JSON,
            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The CSRF token is missing or wrong", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "An account has this username, in any letter case",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse signUp(@Valid @RequestBody SignUpRequest signUp, HttpServletRequest request,
            HttpServletResponse response) {
        UserResponse user = userService.signUp(signUp.username(), signUp.password());
        sessionLogin.logIn(user, request, response);
        return user;
    }
}
