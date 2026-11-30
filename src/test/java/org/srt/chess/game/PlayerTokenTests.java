package org.srt.chess.game;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerTokenTests {

    @Test
    void isFortyThreeBase64UrlCharacters() {
        // 32 bytes are 256 bits; base64 carries 6 bits per character, so 43 characters without padding.
        assertThat(PlayerToken.generate().value()).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    void isNeverTheSameTwice() {
        Set<String> tokens = Stream.generate(PlayerToken::generate)
                .limit(1000)
                .map(PlayerToken::value)
                .collect(Collectors.toSet());

        assertThat(tokens).hasSize(1000);
    }

    @Test
    void hashesWithSha256AsHex() {
        // The SHA-256 test vector for "abc" from FIPS 180-2.
        assertThat(new PlayerToken("abc").hash())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void hashIsStableAndNotTheToken() {
        PlayerToken token = PlayerToken.generate();

        assertThat(token.hash())
                .isEqualTo(new PlayerToken(token.value()).hash())
                .isNotEqualTo(token.value())
                .matches("[0-9a-f]{64}");
    }

    @Test
    void hidesTheValueInToString() {
        PlayerToken token = PlayerToken.generate();

        assertThat(token.toString()).doesNotContain(token.value());
    }
}
