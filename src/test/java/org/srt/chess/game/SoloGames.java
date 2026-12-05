package org.srt.chess.game;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts solo games over real HTTP, for tests that need one but aren't about starting it. Every API test starts its
 * solo games here, so that a change to the request changes only this class, as {@link FriendGames} does for friend
 * games. Tests about the request itself ({@link GameApiTests}) send their own.
 */
public final class SoloGames {

    private SoloGames() {
    }

    /**
     * Starts a solo game, owned by the user of this client.
     *
     * @param owner a client logged in as the user who plays both sides
     * @return the game as its owner sees it
     */
    public static GameResponse start(RestTestClient owner) {
        GameResponse game = owner.post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("mode", GameMode.SOLO))
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }
}
