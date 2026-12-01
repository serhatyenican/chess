package org.srt.chess.game;

import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/**
 * The game logic between the API and the engine. It knows nothing about HTTP, so the STOMP handlers of v2 can use it
 * too (ADR 0003).
 * <p>
 * Each method maps the game to its response inside its transaction. The response doesn't read the lazily loaded moves
 * today, but with {@code open-in-view} off, anything lazy must be read here and not in the controller.
 * <p>
 * Every change to an existing game (join, move, ending it, a draw offer and its answer) publishes a
 * {@link GameChanged}, which {@link GameBroadcaster} sends to everyone watching once the transaction has committed
 * (ADR 0016). Starting a game publishes nothing: nobody can be watching a game before its link exists.
 */
@Service
@Transactional
class GameService {

    private final GameRepository gameRepository;

    private final RandomGenerator colorRandom;

    private final ApplicationEventPublisher eventPublisher;

    GameService(GameRepository gameRepository, RandomGenerator colorRandom, ApplicationEventPublisher eventPublisher) {
        this.gameRepository = gameRepository;
        this.colorRandom = colorRandom;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Starts a game of this mode in the starting position and saves it. In a friend game the caller becomes its
     * first player, with a random color, and the answer carries their token.
     *
     * @param timeControl the time control of a friend game, or {@code null} for no time limit
     * @throws InvalidTimeControlException if the time control is not one of the allowed ones, or the game is solo
     */
    GameResponse start(GameMode mode, TimeControl timeControl) {
        return switch (mode) {
            case SOLO -> startSoloGame(timeControl);
            case FRIEND -> startFriendGame(timeControl);
        };
    }

    private GameResponse startSoloGame(TimeControl timeControl) {
        if (timeControl != null) {
            throw InvalidTimeControlException.soloGame();
        }
        return GameResponse.of(gameRepository.save(Game.start()));
    }

    private GameResponse startFriendGame(TimeControl timeControl) {
        if (timeControl != null && !timeControl.isAllowed()) {
            throw InvalidTimeControlException.notAllowed(timeControl);
        }
        Color color = colorRandom.nextBoolean() ? Color.WHITE : Color.BLACK;
        PlayerToken token = PlayerToken.generate();
        Game game = timeControl == null ? Game.startFriendGame() : Game.startFriendGame(timeControl);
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
        Game game = find(id);
        PlayerToken token = PlayerToken.generate();
        Color color = game.join(token.hash());
        return GameResponse.forNewPlayer(saveChanged(game), color, token);
    }

    /**
     * Returns the game with this id, with the caller's color if the token belongs to one of its players.
     *
     * @throws GameNotFoundException if there is none
     */
    @Transactional(readOnly = true)
    GameResponse get(UUID id, Optional<PlayerToken> token) {
        return GameResponse.forCaller(find(id), token);
    }

    /**
     * Returns the color of the player this token belongs to in the game with this id. Returns nothing for a solo
     * game, an unknown game, and a token that isn't one of the game's players'.
     */
    @Transactional(readOnly = true)
    Optional<Color> colorOf(UUID id, PlayerToken token) {
        return gameRepository.findById(id).flatMap(game -> game.colorOf(token));
    }

    /**
     * Plays a move in the game with this id and stores it. The game is flushed here, so a conflict with another
     * request fails inside this method rather than at commit, after the method has returned.
     *
     * @param text  the move in UCI notation, e.g. {@code "e7e8q"}
     * @param token the caller's player token, if the request carried one; only friend games look at it
     * @throws GameNotFoundException       if there is no such game
     * @throws InvalidMoveException        if the text is not a move
     * @throws NotAPlayerException         if it is a friend game and the token is not one of its players'
     * @throws GameOverException           if the game has already ended
     * @throws WaitingForOpponentException if it is a friend game that still waits for its second player
     * @throws NotYourTurnException        if it is the other player's turn
     * @throws IllegalMoveException        if the move is not legal in the game's position
     */
    GameResponse play(UUID id, String text, Optional<PlayerToken> token) {
        Game game = find(id);
        game.play(readMove(text), token);
        return GameResponse.forCaller(saveChanged(game), token);
    }

    /**
     * Changes the status of the game with this id. Three changes are allowed: leaving ({@code LEFT}) and, in a friend
     * game, resigning ({@code RESIGNED}) and accepting the opponent's draw offer ({@code DRAW_AGREED}, ADR 0017). The
     * other endings come from playing moves.
     * <p>
     * The requested status is checked before the game is loaded: a status no client may set is wrong for any game, so
     * it needs no database query. The switch lists every status, so a new one doesn't compile until it is decided here.
     *
     * @throws StatusChangeNotAllowedException if the requested status is not {@code LEFT}, {@code RESIGNED} or
     *                                         {@code DRAW_AGREED}, if a player leaves a friend game with both
     *                                         players, or if someone resigns or agrees to a draw in a solo game
     * @throws GameNotFoundException           if there is no such game
     * @throws NotAPlayerException             if it is a friend game and the token is not one of its players'
     * @throws GameOverException               if the game has already ended
     * @throws WaitingForOpponentException     if a player resigns a friend game that still waits for its second player
     * @throws DrawOfferException              if a player agrees to a draw without an open offer from the opponent
     */
    GameResponse changeStatus(UUID id, GameStatus requested, Optional<PlayerToken> token) {
        Consumer<Game> change = switch (requested) {
            case LEFT -> game -> game.leave(token);
            case RESIGNED -> game -> game.resign(token);
            case DRAW_AGREED -> game -> game.acceptDraw(token);
            case IN_PROGRESS, CHECKMATE, STALEMATE -> throw new StatusChangeNotAllowedException(requested);
        };
        Game game = find(id);
        change.accept(game);
        return GameResponse.forCaller(saveChanged(game), token);
    }

    /**
     * Offers the opponent a draw in the friend game with this id (ADR 0017).
     *
     * @throws GameNotFoundException       if there is no such game
     * @throws DrawOfferException          if it is a solo game, or an offer is already open
     * @throws NotAPlayerException         if the token is not one of the game's players'
     * @throws GameOverException           if the game has already ended
     * @throws WaitingForOpponentException if it still waits for its second player
     */
    GameResponse offerDraw(UUID id, Optional<PlayerToken> token) {
        Game game = find(id);
        game.offerDraw(token);
        return GameResponse.forCaller(saveChanged(game), token);
    }

    /**
     * Removes the open draw offer in the friend game with this id: the offerer withdraws it, or the other player
     * declines it (ADR 0017).
     *
     * @throws GameNotFoundException if there is no such game
     * @throws DrawOfferException    if it is a solo game, or there is no open offer
     * @throws NotAPlayerException   if the token is not one of the game's players'
     * @throws GameOverException     if the game has already ended
     */
    GameResponse cancelDrawOffer(UUID id, Optional<PlayerToken> token) {
        Game game = find(id);
        game.cancelDrawOffer(token);
        return GameResponse.forCaller(saveChanged(game), token);
    }

    /**
     * Saves a changed game and announces the change. The game is flushed here, so a conflict with another request
     * fails inside the service method rather than at commit, and the announced game carries the new version.
     */
    private Game saveChanged(Game game) {
        Game saved = gameRepository.saveAndFlush(game);
        eventPublisher.publishEvent(GameChanged.of(saved));
        return saved;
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
