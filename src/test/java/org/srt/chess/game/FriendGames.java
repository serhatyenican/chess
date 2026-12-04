package org.srt.chess.game;

import org.springframework.http.MediaType;
import org.srt.chess.LoggedInClient;
import org.srt.chess.game.clock.TimeControl;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts friend games over real HTTP, for tests that need one but aren't about starting it. Every API test starts its
 * friend games here, so that a change to the request changes only this class. Each game is for the opponent, the only
 * user who may join it (ADR 0021).
 * Tests about the request itself ({@link StartFriendGameApiTests}, {@link TimedGameApiTests}) send their own.
 */
public final class FriendGames {

    private FriendGames() {
    }

    /**
     * Starts a friend game without a time limit, which waits for its opponent.
     *
     * @param creator  the user who starts the game and takes a seat in it
     * @param opponent the user the game is meant for, the only one who may join it (ADR 0021)
     * @return the game as the creator sees it
     */
    public static GameResponse start(LoggedInClient creator, LoggedInClient opponent) {
        return start(creator, opponent, null);
    }

    /**
     * Starts a friend game with this time control, or without a time limit if it is {@code null}, which waits for its
     * opponent.
     *
     * @param creator  the user who starts the game and takes a seat in it
     * @param opponent the user the game is meant for, who may join it later
     * @return the game as the creator sees it
     */
    public static GameResponse start(LoggedInClient creator, LoggedInClient opponent, TimeControl timeControl) {
        Map<String, Object> body = new HashMap<>();
        body.put("mode", GameMode.FRIEND);
        body.put("opponent", opponent.username());
        if (timeControl != null) {
            body.put("timeControl", timeControl);
        }
        GameResponse game = creator.client().post().uri("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }

    /**
     * Starts a friend game without a time limit, and lets the opponent join it.
     *
     * @return the game as the opponent sees it after joining
     */
    public static GameResponse startAndJoin(LoggedInClient creator, LoggedInClient opponent) {
        return startAndJoin(creator, opponent, null);
    }

    /**
     * Starts a friend game with this time control, or without a time limit if it is {@code null}, and lets the
     * opponent join it.
     *
     * @return the game as the opponent sees it after joining
     */
    public static GameResponse startAndJoin(LoggedInClient creator, LoggedInClient opponent, TimeControl timeControl) {
        return join(opponent, start(creator, opponent, timeControl).id());
    }

    /**
     * Lets this user join the friend game with this id.
     *
     * @return the game as the joiner sees it
     */
    public static GameResponse join(LoggedInClient joiner, UUID id) {
        GameResponse game = joiner.client().post().uri("/api/games/{id}/players", id)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(GameResponse.class)
                .returnResult()
                .getResponseBody();
        assertThat(game).isNotNull();
        return game;
    }
}
