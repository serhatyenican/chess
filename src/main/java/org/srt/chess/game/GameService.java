package org.srt.chess.game;

import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.srt.chess.game.clock.GameClock;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.game.exception.DrawOfferException;
import org.srt.chess.game.exception.GameNotFoundException;
import org.srt.chess.game.exception.GameOverException;
import org.srt.chess.game.exception.IllegalMoveException;
import org.srt.chess.game.exception.InvalidMoveException;
import org.srt.chess.game.exception.InvalidOpponentException;
import org.srt.chess.game.exception.InvalidTimeControlException;
import org.srt.chess.game.exception.JoinNotAllowedException;
import org.srt.chess.game.exception.MoveNotFoundException;
import org.srt.chess.game.exception.NotAPlayerException;
import org.srt.chess.game.exception.NotInvitedException;
import org.srt.chess.game.exception.NotYourTurnException;
import org.srt.chess.game.exception.OpponentRequestException;
import org.srt.chess.game.exception.StatusChangeNotAllowedException;
import org.srt.chess.game.exception.UndoNotAllowedException;
import org.srt.chess.game.exception.WaitingForOpponentException;
import org.srt.chess.user.User;
import org.srt.chess.user.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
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
 * {@link GameChanged}, which {@link org.srt.chess.game.live.GameBroadcaster} sends to the game's subscribers once
 * the transaction has committed (ADR 0016). Starting a game publishes nothing: nobody can have subscribed to a game
 * before it exists.
 * <p>
 * Each method reads the current time once from the {@link Clock} bean (ADR 0018), so a change, its answer and its push
 * all use the same moment. Tests replace the bean to move time by hand.
 * <p>
 * A change that arrives after the running clock has reached zero is refused, and the game ends on time instead
 * (ADR 0018), also when the scheduled {@link GameTimeoutJob} hasn't got to it yet.
 */
@Service
@Transactional
public class GameService {

    private final GameRepository gameRepository;

    private final RandomGenerator colorRandom;

    private final ApplicationEventPublisher eventPublisher;

    private final Clock clock;

    private final GameTimeouts gameTimeouts;

    private final UserRepository userRepository;

    GameService(GameRepository gameRepository, RandomGenerator colorRandom, ApplicationEventPublisher eventPublisher,
            Clock clock, GameTimeouts gameTimeouts, UserRepository userRepository) {
        this.gameRepository = gameRepository;
        this.userRepository = userRepository;
        this.colorRandom = colorRandom;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
        this.gameTimeouts = gameTimeouts;
    }

    /**
     * Starts a game of this mode in the starting position and saves it. The caller becomes its first player: the
     * owner of a solo game, or a friend game's player with a random color.
     *
     * @param userId      the logged-in user who starts the game
     * @param timeControl the time control of a friend game, or {@code null} for no time limit
     * @param opponent    the username of the user a friend game is meant for, in any letter case (ADR 0021); null for
     *                    a solo game
     * @throws InvalidTimeControlException if the time control is not one of the allowed ones, or the game is solo
     * @throws OpponentRequestException    if a solo game is given an opponent, or a friend game none
     * @throws InvalidOpponentException    if no user has the opponent's username, or it is the caller's own
     */
    public GameResponse start(UUID userId, GameMode mode, TimeControl timeControl, String opponent) {
        User user = user(userId);
        return switch (mode) {
            case SOLO -> startSoloGame(user, timeControl, opponent);
            case FRIEND -> startFriendGame(user, timeControl, opponent);
        };
    }

    private GameResponse startSoloGame(User owner, TimeControl timeControl, String opponent) {
        if (timeControl != null) {
            throw InvalidTimeControlException.soloGame();
        }
        if (opponent != null) {
            throw OpponentRequestException.soloGame();
        }
        return GameResponse.forCaller(gameRepository.save(Game.start(owner)), owner.id(), now());
    }

    private GameResponse startFriendGame(User creator, TimeControl timeControl, String opponent) {
        if (timeControl != null && !timeControl.isAllowed()) {
            throw InvalidTimeControlException.notAllowed(timeControl);
        }
        if (opponent == null) {
            throw OpponentRequestException.missing();
        }
        User invitedUser = invitedUser(creator, opponent);
        Color color = colorRandom.nextBoolean() ? Color.WHITE : Color.BLACK;
        Game game = timeControl == null
                ? Game.startFriendGame(invitedUser)
                : Game.startFriendGame(timeControl, invitedUser);
        game.addPlayer(creator, color);
        return GameResponse.forCaller(gameRepository.save(game), creator.id(), now());
    }

    /**
     * Returns the user with this username, in any letter case, whom the creator may invite: anyone but themselves.
     * They are compared by id, so writing one's own name in another letter case doesn't get around it.
     */
    private User invitedUser(User creator, String opponent) {
        User invitedUser = userRepository.findByUsernameInAnyCase(opponent)
                .orElseThrow(() -> InvalidOpponentException.unknown(opponent));
        if (invitedUser.id().equals(creator.id())) {
            throw InvalidOpponentException.yourself();
        }
        return invitedUser;
    }

    /**
     * Makes the caller the second player of the friend game with this id. The answer carries their color.
     *
     * @param userId the logged-in user who joins
     * @throws GameNotFoundException   if there is no such game
     * @throws JoinNotAllowedException if it is a solo game, it already has both players, or the user is its first
     *                                 player
     * @throws GameOverException       if the game has ended
     */
    public GameResponse join(UUID userId, UUID gameId) {
        Instant now = now();
        Game game = find(gameId);
        game.join(user(userId));
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Returns the game with this id, saying whether and which side the logged-in user plays. Only its players may see
     * it (ADR 0023).
     *
     * @throws GameNotFoundException if there is none
     * @throws NotAPlayerException   if the user is not a player of the game
     */
    @Transactional(readOnly = true)
    public GameResponse get(UUID userId, UUID gameId) {
        Game game = find(gameId);
        game.requireVisibleTo(userId);
        return GameResponse.forCaller(game, userId, now());
    }

    /**
     * Returns a page of the games this user plays (#207), ongoing first, then the one that changed last first. Games
     * they are only invited to aren't listed.
     *
     * @param page the number of the page, 0 for the first
     * @param size the number of games per page
     */
    @Transactional(readOnly = true)
    public GameListResponse list(UUID userId, int page, int size) {
        Slice<GameSummary> games = gameRepository.findSummaries(userId, PageRequest.of(page, size));
        return new GameListResponse(games.getContent(), games.hasNext());
    }

    /**
     * Returns whether this user may see the game with this id, and so subscribe to its live updates: only a player
     * may (ADR 0023). False for an unknown game.
     */
    @Transactional(readOnly = true)
    public boolean canSee(UUID userId, UUID gameId) {
        return gameRepository.findById(gameId).map(game -> game.isPlayer(userId)).orElse(false);
    }

    /**
     * Returns the color this user plays in the friend game with this id. Returns nothing for a solo game, an unknown
     * game, and a user who isn't one of the game's players.
     */
    @Transactional(readOnly = true)
    public Optional<Color> colorOf(UUID userId, UUID gameId) {
        return gameRepository.findById(gameId).flatMap(game -> game.colorOf(userId));
    }

    /**
     * Plays a move in the game with this id and stores it. The game is flushed here, so a conflict with another
     * request fails inside this method rather than at commit, after the method has returned.
     *
     * @param userId the logged-in user who moves
     * @param text   the move in UCI notation, e.g. {@code "e7e8q"}
     * @throws GameNotFoundException       if there is no such game
     * @throws InvalidMoveException        if the text is not a move
     * @throws NotAPlayerException         if the user is not one of the game's players
     * @throws GameOverException           if the game has already ended, or the mover's time has run out, which ends it
     * @throws WaitingForOpponentException if it is a friend game that still waits for its second player
     * @throws NotYourTurnException        if it is the other player's turn
     * @throws IllegalMoveException        if the move is not legal in the game's position
     */
    public GameResponse play(UUID userId, UUID gameId, String text) {
        Instant now = now();
        Game game = findInTime(gameId, now);
        game.play(readMove(text), userId, now);
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Changes the status of the game with this id. Four changes are allowed: leaving ({@code LEFT}) and, in a friend
     * game, resigning ({@code RESIGNED}), accepting the opponent's draw offer ({@code DRAW_AGREED}, ADR 0017) and
     * declining an invite ({@code DECLINED}, ADR 0021). The other endings come from playing moves.
     * <p>
     * The requested status is checked before the game is loaded: a status no client may set is wrong for any game, so
     * it needs no database query. The switch lists every status, so a new one doesn't compile until it is decided here.
     *
     * @throws StatusChangeNotAllowedException if the requested status is not {@code LEFT}, {@code RESIGNED},
     *                                         {@code DRAW_AGREED} or {@code DECLINED}, if a player leaves or the
     *                                         invited user declines a friend game with both players, or if someone
     *                                         resigns or agrees to a draw in a solo game
     * @throws GameNotFoundException           if there is no such game
     * @throws NotAPlayerException             if the user is not one of the game's players
     * @throws NotInvitedException             if the user declines a game they aren't invited to
     * @throws GameOverException               if the game has already ended, or the running clock has reached zero,
     *                                         which ends it on time
     * @throws WaitingForOpponentException     if a player resigns a friend game that still waits for its second player
     * @throws DrawOfferException              if a player agrees to a draw without an open offer from the opponent
     */
    public GameResponse changeStatus(UUID userId, UUID gameId, GameStatus requested) {
        Instant now = now();
        Consumer<Game> change = switch (requested) {
            case LEFT -> game -> game.leave(userId);
            case RESIGNED -> game -> game.resign(userId, now);
            case DRAW_AGREED -> game -> game.acceptDraw(userId, now);
            case DECLINED -> game -> game.decline(userId);
            case IN_PROGRESS, CHECKMATE, STALEMATE, TIMEOUT -> throw new StatusChangeNotAllowedException(requested);
        };
        Game game = findInTime(gameId, now);
        change.accept(game);
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Offers the opponent a draw in the friend game with this id (ADR 0017).
     *
     * @throws GameNotFoundException       if there is no such game
     * @throws DrawOfferException          if it is a solo game, or an offer is already open
     * @throws NotAPlayerException         if the user is not one of the game's players
     * @throws GameOverException           if the game has already ended, or the running clock has reached zero, which
     *                                     ends it on time
     * @throws WaitingForOpponentException if it still waits for its second player
     */
    public GameResponse offerDraw(UUID userId, UUID gameId) {
        Instant now = now();
        Game game = findInTime(gameId, now);
        game.offerDraw(userId);
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Removes the open draw offer in the friend game with this id: the offerer withdraws it, or the other player
     * declines it (ADR 0017).
     *
     * @throws GameNotFoundException if there is no such game
     * @throws DrawOfferException    if it is a solo game, or there is no open offer
     * @throws NotAPlayerException   if the user is not one of the game's players
     * @throws GameOverException     if the game has already ended, or the running clock has reached zero, which ends
     *                               it on time
     */
    public GameResponse cancelDrawOffer(UUID userId, UUID gameId) {
        Instant now = now();
        Game game = findInTime(gameId, now);
        game.cancelDrawOffer(userId);
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Takes back the last move of the solo game with this id (#176). Only its owner may; a solo game has no clock.
     *
     * @param userId the logged-in user who takes the move back
     * @param ply    the number of the move to take back, which must be the last one
     * @throws GameNotFoundException   if there is no such game
     * @throws UndoNotAllowedException if it is a friend game, it was left, or the move is not the last one
     * @throws NotAPlayerException     if the user is not the game's owner
     * @throws MoveNotFoundException   if the game has no move with this number
     */
    public GameResponse undo(UUID userId, UUID gameId, int ply) {
        Instant now = now();
        Game game = find(gameId);
        game.undo(ply, userId);
        return GameResponse.forCaller(saveChanged(game, now), userId, now);
    }

    /**
     * Saves a changed game and announces the change. The game is flushed here, so a conflict with another request
     * fails inside the service method rather than at commit, and the announced game carries the new version.
     */
    private Game saveChanged(Game game, Instant now) {
        Game saved = gameRepository.saveAndFlush(game);
        eventPublisher.publishEvent(GameChanged.of(saved, now));
        return saved;
    }

    /**
     * Loads the logged-in user. A reference from {@code getReferenceById} would save no query (#297): Hibernate loads
     * the row on the first call to {@code id()}, which it doesn't know as the id getter, and the answer reads the
     * username anyway.
     *
     * @throws IllegalStateException if there is no such account: the session belongs to an account, and accounts
     *                               can't be deleted, so that is our own mistake
     */
    private User user(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("No account with id " + userId));
    }

    private Instant now() {
        return GameClock.now(clock);
    }

    private Game find(UUID gameId) {
        return gameRepository.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
    }

    /**
     * Returns the game with this id for a change by a player. If its running clock has reached zero, the change comes
     * too late: the game ends on time and the change is refused (ADR 0018).
     * <p>
     * The ending runs in a transaction of its own ({@link GameTimeouts#endOnTime}), which commits although the
     * exception rolls back this method's transaction; this transaction has changed nothing yet. The price: while the
     * ending runs, this request holds two database connections, its own suspended one and the new one. That is fine
     * for two players per game; if many late requests ever arrived at once and used up the pool, the check would move
     * in front of the transaction, for example into a facade without {@code @Transactional}.
     * <p>
     * The time is checked before who the caller is, so even someone who isn't a player learns that the time has run
     * out, as the job would tell everyone within a second anyway.
     */
    private Game findInTime(UUID gameId, Instant now) {
        Game game = find(gameId);
        if (game.isOutOfTime(now)) {
            gameTimeouts.endOnTime(gameId, now);
            throw new GameOverException(gameId, GameStatus.TIMEOUT);
        }
        return game;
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
