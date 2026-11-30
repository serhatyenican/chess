package org.srt.chess.game;

import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * The game logic between the API and the engine. It knows nothing about HTTP, so the STOMP handlers of v2 can use it
 * too (ADR 0003).
 * <p>
 * Each method maps the game to its response inside its transaction. The response doesn't read the lazily loaded moves
 * today, but with {@code open-in-view} off, anything lazy must be read here and not in the controller.
 */
@Service
@Transactional
class GameService {

    private final GameRepository gameRepository;

    private final RandomGenerator colorRandom;

    GameService(GameRepository gameRepository, RandomGenerator colorRandom) {
        this.gameRepository = gameRepository;
        this.colorRandom = colorRandom;
    }

    /**
     * Starts a game of this mode in the starting position and saves it. In a friend game the caller becomes its
     * first player, with a random color, and the answer carries their token.
     */
    GameResponse start(GameMode mode) {
        return switch (mode) {
            case SOLO -> GameResponse.of(gameRepository.save(Game.start()));
            case FRIEND -> startFriendGame();
        };
    }

    private GameResponse startFriendGame() {
        Color color = colorRandom.nextBoolean() ? Color.WHITE : Color.BLACK;
        PlayerToken token = PlayerToken.generate();
        Game game = Game.startFriendGame();
        game.addPlayer(color, token.hash());
        return GameResponse.forNewPlayer(gameRepository.save(game), color, token);
    }

    /**
     * Makes the caller the second player of the friend game with this id. The answer carries their color and token.
     *
     * @throws GameNotFoundException   if there is no such game
     * @throws JoinNotAllowedException if it is a solo game, or it already has both players
     * @throws GameOverException       if the game has ended
     */
    GameResponse join(UUID id) {
        Game game = gameRepository.findWithVersionIncrementById(id).orElseThrow(() -> new GameNotFoundException(id));
        PlayerToken token = PlayerToken.generate();
        Color color = game.join(token.hash());
        return GameResponse.forNewPlayer(gameRepository.saveAndFlush(game), color, token);
    }

    /**
     * Returns the game with this id.
     *
     * @throws GameNotFoundException if there is none
     */
    @Transactional(readOnly = true)
    GameResponse get(UUID id) {
        return GameResponse.of(find(id));
    }

    /**
     * Plays a move in the game with this id and stores it. The game is flushed here, so a conflict with another
     * request fails inside this method rather than at commit, after the method has returned.
     *
     * @param text the move in UCI notation, e.g. {@code "e7e8q"}
     * @throws GameNotFoundException if there is no such game
     * @throws InvalidMoveException  if the text is not a move
     * @throws GameOverException     if the game has already ended
     * @throws IllegalMoveException  if the move is not legal in the game's position
     */
    GameResponse play(UUID id, String text) {
        Game game = find(id);
        game.play(readMove(text));
        return GameResponse.of(gameRepository.saveAndFlush(game));
    }

    /**
     * Changes the status of the game with this id. The only change allowed is leaving: {@code IN_PROGRESS} to
     * {@code LEFT}. The other endings come from playing moves.
     * <p>
     * The requested status is checked before the game is loaded: a status other than {@code LEFT} is wrong for any
     * game, so it needs no database query.
     *
     * @throws StatusChangeNotAllowedException if the requested status is not {@code LEFT}
     * @throws GameNotFoundException           if there is no such game
     * @throws GameOverException               if the game has already ended
     */
    GameResponse changeStatus(UUID id, GameStatus requested) {
        if (requested != GameStatus.LEFT) {
            throw new StatusChangeNotAllowedException(requested);
        }
        Game game = find(id);
        game.leave();
        return GameResponse.of(gameRepository.saveAndFlush(game));
    }

    private Game find(UUID id) {
        return gameRepository.findById(id).orElseThrow(() -> new GameNotFoundException(id));
    }

    // Only the parsing is caught: any other IllegalArgumentException is our own bug and must stay a 500.
    private static Move readMove(String text) {
        try {
            return Move.of(text);
        } catch (IllegalArgumentException e) {
            throw new InvalidMoveException(e);
        }
    }
}
