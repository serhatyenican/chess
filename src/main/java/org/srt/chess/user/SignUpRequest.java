package org.srt.chess.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * The body of {@code POST /api/users} (ADR 0019).
 * <p>
 * The password's upper limit is in bytes, not characters: bcrypt ignores everything after 72 bytes, and Spring's
 * encoder refuses longer input. {@code @Size} counts characters, and a character such as {@code ü} takes two bytes,
 * hence {@link MaxUtf8Bytes}. Its {@code toString} hides the password, so it doesn't end up in a log by accident.
 *
 * @param username 3–20 letters, digits or {@code _}
 * @param password at least 8 characters, at most 72 bytes in UTF-8
 */
record SignUpRequest(
        @Schema(requiredMode = REQUIRED, pattern = "^[A-Za-z0-9_]{3,20}$", example = "serhat",
                description = "3–20 letters, digits or _. Shown to others as typed; not case-sensitive, so `Serhat` "
                        + "and `serhat` are the same account")
        @NotNull @Pattern(regexp = User.USERNAME_PATTERN)
        String username,

        @Schema(requiredMode = REQUIRED, minLength = 8, format = "password",
                description = "At least 8 characters, at most 72 bytes in UTF-8 (72 characters without accents or "
                        + "other non-ASCII letters)")
        @NotNull @Size(min = 8) @MaxUtf8Bytes(72)
        String password) {

    @Override
    public String toString() {
        return "SignUpRequest[username=" + username + ", password=***]";
    }
}
