package org.srt.chess.game;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The secret that makes a browser one of the players of a friend game (ADR 0015). The player sends it as
 * {@code Authorization: Bearer <token>}; the server stores only its {@link #hash()}.
 * <p>
 * {@link #toString()} hides the value, so a token never ends up in a log by accident.
 *
 * @param value 32 random bytes, base64url-encoded without padding: 43 characters
 */
record PlayerToken(String value) {

    private static final int BYTES = 32;

    // SecureRandom is thread-safe, so one instance serves all requests.
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    /**
     * Returns a new token that can't be guessed.
     */
    static PlayerToken generate() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return new PlayerToken(ENCODER.encodeToString(bytes));
    }

    /**
     * Returns the SHA-256 hash of the token as 64 hex characters, the form in which it is stored.
     * <p>
     * A fast hash is enough: slow hashes such as bcrypt protect guessable passwords, and a token of 32 random bytes
     * can't be guessed however fast each try is.
     */
    String hash() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            // Every Java runtime must support SHA-256.
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "PlayerToken[***]";
    }
}
