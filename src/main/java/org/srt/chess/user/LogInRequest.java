package org.srt.chess.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * The body of {@code POST /api/session}. The sign-up rules aren't checked here: a name or password that breaks them
 * simply doesn't log in, with the same 401 as any other wrong login. Its {@code toString} hides the password.
 *
 * @param username the username, in any letter case
 * @param password the password
 */
record LogInRequest(
        @Schema(requiredMode = REQUIRED, example = "serhat", description = "The username, in any letter case")
        @NotNull
        String username,

        @Schema(requiredMode = REQUIRED, format = "password")
        @NotNull
        String password) {

    @Override
    public String toString() {
        return "LogInRequest[username=" + username + ", password=***]";
    }
}
