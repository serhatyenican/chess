package org.srt.chess.user;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * A user as the API shows it: never the password or its hash.
 */
public record UserResponse(
        @Schema(requiredMode = REQUIRED, description = "The account's id")
        UUID id,

        @Schema(requiredMode = REQUIRED, description = "The username as it was typed at sign-up")
        String username) {

    static UserResponse of(User user) {
        return new UserResponse(user.id(), user.username());
    }
}
