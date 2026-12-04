package org.srt.chess.game;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.GameResult;
import org.srt.chess.engine.Move;
import org.srt.chess.engine.Position;
import org.srt.chess.engine.San;
import org.srt.chess.game.clock.GameClock;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.game.exception.DrawOfferException;
import org.srt.chess.game.exception.GameOverException;
import org.srt.chess.game.exception.IllegalMoveException;
import org.srt.chess.game.exception.JoinNotAllowedException;
import org.srt.chess.game.exception.MoveNotFoundException;
import org.srt.chess.game.exception.NotAPlayerException;
import org.srt.chess.game.exception.NotInvitedException;
import org.srt.chess.game.exception.NotYourTurnException;
import org.srt.chess.game.exception.StatusChangeNotAllowedException;
import org.srt.chess.game.exception.UndoNotAllowedException;
import org.srt.chess.game.exception.WaitingForOpponentException;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A stored game: its current position as FEN, its status and winner, and the moves played so far (ADR 0011).
 * <p>
 * Its mode says who plays it: a solo game has one player, its owner, who plays both sides; a friend game has up to
 * two, one per color (ADR 0020). A friend game may have a time control, and then has clocks (ADR 0018).
 * <p>
 * The id is a random UUID set when the game is created, so it is known before saving and the game's link can't be
 * guessed (ADR 0010). {@code version} is for optimistic locking: saving a game that another request changed in the
 * meantime fails instead of overwriting that change.
 */
@Entity
@Table(name = "games")
public class Game {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    private GameStatus status;

    @Enumerated(EnumType.STRING)
    private GameMode mode;

    @Enumerated(EnumType.STRING)
    private Color winner;

    @Enumerated(EnumType.STRING)
    private Color drawOfferedBy;

    private String fen;

    // Null for a game without a time limit: Hibernate reads an embeddable whose columns are all null as null.
    @Embedded
    private GameClock clock;

    // A Long, not a long: since the id is set in Java, Spring Data sees from a null version that a game is new
    // and inserts it, instead of first looking it up (ADR 0011).
    @Version
    private Long version;

    @CreationTimestamp
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    // orphanRemoval: a move taken out of the list is deleted from the table, so a solo game can take moves back.
    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("ply")
    private List<GameMove> moves = new ArrayList<>();

    @OneToMany(mappedBy = "game", cascade = CascadeType.ALL)
    private List<Player> players = new ArrayList<>();

    // The only user who may join this friend game (ADR 0021); null in a solo game.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invited_user_id")
    private User invitedUser;

    protected Game() {
        // for JPA
    }

    private Game(UUID id, GameMode mode, String fen) {
        this.id = id;
        this.status = GameStatus.IN_PROGRESS;
        this.mode = mode;
        this.fen = fen;
    }

    /**
     * Returns a new, not yet saved solo game in the starting position, with its owner as its only player.
     */
    public static Game start(User owner) {
        Game game = new Game(UUID.randomUUID(), GameMode.SOLO, Fen.STARTING_POSITION);
        game.players.add(new Player(game, owner, null));
        return game;
    }

    /**
     * Returns a new, not yet saved friend game in the starting position, still without players.
     *
     * @param invitedUser the only user who may join it (ADR 0021): every friend game is for one named opponent
     */
    public static Game startFriendGame(User invitedUser) {
        Game game = new Game(UUID.randomUUID(), GameMode.FRIEND, Fen.STARTING_POSITION);
        game.invitedUser = Objects.requireNonNull(invitedUser, "A friend game needs its invited user");
        return game;
    }

    /**
     * Returns a new, not yet saved friend game with this time control, still without players. Both sides start with
     * the full time, and no clock runs until White's first move (ADR 0018). The time control is not checked here;
     * the service only passes allowed ones.
     *
     * @param invitedUser the only user who may join it (see {@link #startFriendGame(User)})
     */
    public static Game startFriendGame(TimeControl timeControl, User invitedUser) {
        Game game = startFriendGame(invitedUser);
        game.clock = GameClock.start(timeControl);
        return game;
    }

    /**
     * Plays a move: checks who may move, that the game is in progress and that the move is legal, then updates the
     * position, adds the move to the history, and sets the status and winner from the new position. Either all of
     * this happens or, if an exception is thrown, nothing changes.
     * <p>
     * Only a player may move: in a solo game its owner, who plays both sides, and in a friend game the player of the
     * side to move (ADR 0020). The checks run in this order, so the caller learns the most useful reason first: who
     * they are, then whether the game can take a move at all, then whose turn it is, then the move itself.
     * <p>
     * In a timed game the move hands the running clock to the opponent, or stops the clocks if it ends the game
     * (ADR 0018).
     *
     * @param userId the id of the logged-in user who moves
     * @param now    the moment the move is played, for the clocks
     * @throws NotAPlayerException         if the user is not one of the game's players
     * @throws GameOverException           if the game has already ended
     * @throws WaitingForOpponentException if this is a friend game that still waits for its second player
     * @throws NotYourTurnException        if the user is the player of the side not to move
     * @throws IllegalMoveException        if the move is not legal in the current position, e.g. a promotion without
     *                                     the piece
     */
    void play(Move move, UUID userId, Instant now) {
        Player player = requirePlayer(userId);
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (waitingForOpponent()) {
            throw new WaitingForOpponentException(id);
        }
        Position position = Fen.parse(fen);
        if (!player.plays(position.sideToMove())) {
            throw new NotYourTurnException(id, position.sideToMove());
        }
        if (!position.legalMoves().contains(move)) {
            throw new IllegalMoveException(move);
        }
        Position next = position.play(move);
        GameResult result = GameResult.of(next);
        fen = Fen.toFen(next);
        addMove(move);
        status = GameStatus.from(result.state());
        winner = result.winner().orElse(null);
        Color mover = position.sideToMove();
        clock().ifPresent(clock -> {
            clock.afterMove(mover, now);
            if (status != GameStatus.IN_PROGRESS) {
                clock.stop(mover.opposite(), now);
            }
        });
        // A move answers a draw offer made to the player who moves, as over the board. The offerer may offer and then
        // move; the offer stays for the opponent, unless the move has ended the game (ADR 0017).
        if (drawOfferedBy != mover || status != GameStatus.IN_PROGRESS) {
            drawOfferedBy = null;
        }
    }

    /**
     * Ends the game because a player left it. There is no winner, and the game is kept, so its link still shows it.
     * <p>
     * Only a player may leave: the owner of a solo game at any time, and a player of a friend game only while it still
     * waits for the second one, when there is nobody to win. Once both are there, the game must end with a winner, so
     * leaving is refused with a hint to resign instead (ADR 0017). So no clock ever runs when a game is left.
     *
     * @param userId the id of the logged-in user who leaves
     * @throws NotAPlayerException             if the user is not one of the game's players
     * @throws GameOverException               if the game has already ended
     * @throws StatusChangeNotAllowedException if this is a friend game with both players
     */
    void leave(UUID userId) {
        requirePlayer(userId);
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (mode == GameMode.FRIEND && !waitingForOpponent()) {
            throw new StatusChangeNotAllowedException(
                    "Resign instead: a game between two players ends with a winner");
        }
        status = GameStatus.LEFT;
    }

    /**
     * Ends the friend game because the invited user declined it (ADR 0021). There is no winner, and the game is kept,
     * so the creator's link still shows it. Only the invited user may decline, and only while the game waits for them:
     * once they have joined, the game must end with a winner, so declining is refused with a hint to resign instead,
     * as leaving is.
     *
     * @param userId the id of the logged-in user who declines
     * @throws NotInvitedException             if the user is not the game's invited user, or it is a solo game
     * @throws GameOverException               if the game has already ended
     * @throws StatusChangeNotAllowedException if the invited user has already joined
     */
    void decline(UUID userId) {
        // A solo game has no invited user, so nobody may decline it.
        if (invitedUser == null || !invitedUser.id().equals(userId)) {
            throw NotInvitedException.decline(id);
        }
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (!waitingForOpponent()) {
            throw new StatusChangeNotAllowedException(
                    "Resign instead: a game between two players ends with a winner");
        }
        status = GameStatus.DECLINED;
    }

    /**
     * Takes back the move with this number in a solo game (#176). Only the last move can be taken back, so a request
     * sent twice can't take back two moves. The position is rebuilt by playing the remaining moves from the starting
     * position, where every game starts. A game that ended in checkmate or stalemate goes on again; one that was left
     * stays left.
     *
     * Only the owner may take back moves.
     *
     * @param ply    the number of the move, 1 for White's first move
     * @param userId the id of the logged-in user who takes the move back
     * @throws UndoNotAllowedException if this is a friend game, the game was left, or the move is not the last one
     * @throws NotAPlayerException     if the user is not the game's owner
     * @throws MoveNotFoundException   if the game has no move with this number
     */
    void undo(int ply, UUID userId) {
        if (mode == GameMode.FRIEND) {
            throw UndoNotAllowedException.friendGame(id);
        }
        requirePlayer(userId);
        if (status == GameStatus.LEFT) {
            throw UndoNotAllowedException.left(id);
        }
        if (ply < 1 || ply > moves.size()) {
            throw new MoveNotFoundException(id, ply);
        }
        if (ply != moves.size()) {
            throw UndoNotAllowedException.notLastMove(id, ply, moves.size());
        }
        moves.removeLast();
        Position position = Fen.parse(Fen.STARTING_POSITION);
        for (GameMove played : moves) {
            position = position.play(played.move());
        }
        GameResult result = GameResult.of(position);
        fen = Fen.toFen(position);
        status = GameStatus.from(result.state());
        winner = result.winner().orElse(null);
    }

    /**
     * Ends a friend game because a player resigned: the other player wins (ADR 0017). The checks run in the same order
     * as for a move: whether resigning applies to this kind of game at all, who the caller is, then whether the game
     * can still end. The clocks stop.
     *
     * @param userId the id of the logged-in user who resigns
     * @param now    the moment of resigning, for the clocks
     * @throws StatusChangeNotAllowedException if this is a solo game, which has no opponent to win
     * @throws NotAPlayerException             if the user is not one of the game's players
     * @throws GameOverException               if the game has already ended
     * @throws WaitingForOpponentException     if the game still waits for its second player
     */
    void resign(UUID userId, Instant now) {
        if (mode == GameMode.SOLO) {
            throw new StatusChangeNotAllowedException(
                    "Only a player of a friend game can resign: a solo game has no opponent to win");
        }
        Color player = requirePlayer(userId).color();
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (waitingForOpponent()) {
            throw new WaitingForOpponentException(id);
        }
        status = GameStatus.RESIGNED;
        winner = player.opposite();
        drawOfferedBy = null;
        stopClocks(now);
    }

    /**
     * Offers the opponent a draw (ADR 0017). The offer stays open until the opponent accepts or declines it, makes a
     * move instead, or the offerer withdraws it. There is at most one open offer.
     *
     * @param userId the id of the logged-in user who offers
     * @throws DrawOfferException          if this is a solo game, or an offer is already open, from either player
     * @throws NotAPlayerException         if the user is not one of the game's players
     * @throws GameOverException           if the game has already ended
     * @throws WaitingForOpponentException if the game still waits for its second player
     */
    void offerDraw(UUID userId) {
        if (mode == GameMode.SOLO) {
            throw DrawOfferException.soloGame(id);
        }
        Color player = requirePlayer(userId).color();
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (waitingForOpponent()) {
            throw new WaitingForOpponentException(id);
        }
        if (drawOfferedBy == player) {
            throw DrawOfferException.alreadyOffered(id);
        }
        if (drawOfferedBy != null) {
            throw DrawOfferException.offeredByOpponent(id);
        }
        drawOfferedBy = player;
    }

    /**
     * Removes the open draw offer: the offerer withdraws it, or the other player declines it. Both are the same
     * change, so either player may make it (ADR 0017).
     *
     * @param userId the id of the logged-in user who withdraws or declines
     * @throws DrawOfferException  if this is a solo game, or there is no open offer
     * @throws NotAPlayerException if the user is not one of the game's players
     * @throws GameOverException   if the game has already ended
     */
    void cancelDrawOffer(UUID userId) {
        if (mode == GameMode.SOLO) {
            throw DrawOfferException.soloGame(id);
        }
        requirePlayer(userId);
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (drawOfferedBy == null) {
            throw DrawOfferException.noOffer(id);
        }
        drawOfferedBy = null;
    }

    /**
     * Ends the game in a draw that both players agreed on: the caller accepts the opponent's open offer. There is no
     * winner (ADR 0017). The clocks stop.
     *
     * @param userId the id of the logged-in user who accepts
     * @param now    the moment of accepting, for the clocks
     * @throws StatusChangeNotAllowedException if this is a solo game, which has no draw offers
     * @throws NotAPlayerException             if the user is not one of the game's players
     * @throws GameOverException               if the game has already ended
     * @throws DrawOfferException              if there is no open offer, or only the caller's own
     */
    void acceptDraw(UUID userId, Instant now) {
        if (mode == GameMode.SOLO) {
            throw new StatusChangeNotAllowedException(
                    "Only a player of a friend game can agree to a draw: a solo game has no opponent");
        }
        Color player = requirePlayer(userId).color();
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (drawOfferedBy == null) {
            throw DrawOfferException.noOffer(id);
        }
        if (drawOfferedBy == player) {
            throw DrawOfferException.ownOffer(id);
        }
        status = GameStatus.DRAW_AGREED;
        drawOfferedBy = null;
        stopClocks(now);
    }

    /**
     * Ends the game on time if the running clock has reached zero at this moment: the side to move loses, and the
     * other side wins, always (ADR 0018). An open draw offer goes away, and the clocks stop with the loser's time at
     * zero. Returns whether it ended the game; a game without a running clock, or one that has already ended, stays
     * as it is.
     */
    boolean endOnTime(Instant now) {
        if (!isOutOfTime(now)) {
            return false;
        }
        Color loser = sideToMove();
        status = GameStatus.TIMEOUT;
        winner = loser.opposite();
        drawOfferedBy = null;
        stopClocks(now);
        return true;
    }

    /**
     * Returns whether the game is in progress and its running clock has reached zero at this moment, so that the
     * next change must be ending it on time.
     */
    boolean isOutOfTime(Instant now) {
        return status == GameStatus.IN_PROGRESS && clock().filter(clock -> clock.hasRunOut(now)).isPresent();
    }

    /**
     * Stops the clocks of a timed game that has just ended, charging the side to move the time it has used.
     */
    private void stopClocks(Instant now) {
        clock().ifPresent(clock -> clock.stop(sideToMove(), now));
    }

    private Color sideToMove() {
        return Fen.parse(fen).sideToMove();
    }

    /**
     * Returns the color this user plays in this game: nothing if they aren't one of its players, and nothing for the
     * owner of a solo game, who plays both sides.
     */
    Optional<Color> colorOf(UUID userId) {
        return playerOf(userId).map(Player::color);
    }

    /**
     * Returns whether this user is one of the game's players: its owner, or a player of a friend game.
     */
    boolean isPlayer(UUID userId) {
        return playerOf(userId).isPresent();
    }

    private Optional<Player> playerOf(UUID userId) {
        return players.stream()
                .filter(player -> player.user().id().equals(userId))
                .findFirst();
    }

    /**
     * Returns this user's player in the game, and refuses everyone else (ADR 0020).
     */
    private Player requirePlayer(UUID userId) {
        return playerOf(userId).orElseThrow(() -> NotAPlayerException.change(id));
    }

    /**
     * Returns whether this user may see the game, over REST and over STOMP: only its players and its invited user may,
     * whatever its status, so a declined or cancelled invite stays readable for the invited user (ADR 0021).
     */
    boolean isVisibleTo(UUID userId) {
        boolean invited = invitedUser != null && invitedUser.id().equals(userId);
        return isPlayer(userId) || invited;
    }

    /**
     * Refuses everyone who may not see this game (see {@link #isVisibleTo}).
     *
     * @param userId the id of the logged-in user who wants to see it
     * @throws NotAPlayerException if the user is neither a player nor the invited user
     */
    void requireVisibleTo(UUID userId) {
        if (!isVisibleTo(userId)) {
            throw NotAPlayerException.see(id);
        }
    }

    /**
     * Makes the caller the second player of a friend game, with the color the first player left free, and returns
     * that color.
     * <p>
     * The new player goes into the {@code players} table, which leaves the game's own row as it was. So joining also
     * sets {@code updatedAt}: the row changes, and saving it raises the version like a move does. That makes a Join
     * racing a Leave fail the version check (ADR 0011), and the answer carries the new version (ADR 0016).
     *
     * @param user the account that joins
     * @throws JoinNotAllowedException if this is a solo game, it already has both players, or the user is its first
     *                                 player: one account can't take both seats (ADR 0020)
     * @throws GameOverException       if the game has ended
     * @throws NotInvitedException     if the game is meant for another user (ADR 0021)
     */
    Color join(User user) {
        if (mode != GameMode.FRIEND) {
            throw JoinNotAllowedException.soloGame(id);
        }
        if (status != GameStatus.IN_PROGRESS) {
            throw new GameOverException(id, status);
        }
        if (!waitingForOpponent()) {
            throw JoinNotAllowedException.full(id);
        }
        // A friend game gets its first player when it is started, so a waiting game has exactly one.
        Player first = players.getFirst();
        if (first.user().id().equals(user.id())) {
            throw JoinNotAllowedException.ownGame(id);
        }
        if (!invitedUser.id().equals(user.id())) {
            throw NotInvitedException.join(id);
        }
        Color color = first.color().opposite();
        addPlayer(user, color);
        updatedAt = Instant.now();
        return color;
    }

    /**
     * Adds a move to the game's history, numbered with the next ply. It only records the move, without checking it
     * or changing the position: {@link #play(Move, UUID, Instant)} is the way to play one. Tests use it to set up
     * a history.
     * <p>
     * Adding a move alone doesn't increase {@code version}: the link to the game is stored in the {@code moves}
     * table, so Hibernate sees no change to the game's own row. Playing a move also changes the FEN, which does.
     */
    void addMove(Move move) {
        moves.add(new GameMove(this, moves.size() + 1, move));
    }

    /**
     * Adds this account as the player of the given color. Like {@link #addMove(Move)},
     * it only records the player, without checking the mode or whether the color is free; the database rejects a
     * second player of the same color, and a second seat for the same user.
     * <p>
     * Like adding a move, adding a player alone doesn't increase {@code version}: the new row goes into the
     * {@code players} table, and the game's own row doesn't change. {@link #join(User)} takes care of that.
     */
    void addPlayer(User user, Color color) {
        players.add(new Player(this, user, color));
    }

    public UUID id() {
        return id;
    }

    /**
     * Returns the user this friend game is meant for, the only one who may join it (ADR 0021). Empty for a solo game. It
     * stays set after they have joined.
     */
    public Optional<User> invitedUser() {
        return Optional.ofNullable(invitedUser);
    }

    /**
     * Returns the version that optimistic locking checks. It goes up with every saved change: a move changes the FEN,
     * ending the game changes the status, a draw offer changes {@code drawOfferedBy}, and joining sets
     * {@code updatedAt} (see {@link #join(User)}). Browsers use it to put updates in order (ADR 0016).
     * <p>
     * {@code null} until the game is saved for the first time. Spring Data reads it through this method to tell a new
     * game from a stored one, so it must not fail then.
     */
    public Long version() {
        return version;
    }

    public GameStatus status() {
        return status;
    }

    /**
     * Returns the winner, which only a checkmate, a resignation and a timeout have.
     */
    public Optional<Color> winner() {
        return Optional.ofNullable(winner);
    }

    /**
     * Returns the player who offered a draw that the other hasn't answered yet. A game that has ended has none.
     */
    public Optional<Color> drawOfferedBy() {
        return Optional.ofNullable(drawOfferedBy);
    }

    public GameMode mode() {
        return mode;
    }

    /**
     * Returns the game's clocks, which only a friend game with a time control has.
     */
    Optional<GameClock> clock() {
        return Optional.ofNullable(clock);
    }

    public String fen() {
        return fen;
    }

    /**
     * Returns the moves in the order they were played, as an unmodifiable list.
     */
    public List<GameMove> moves() {
        return List.copyOf(moves);
    }

    /**
     * Returns the moves in the order they were played, each with its SAN and the position after it (#233). The moves
     * are replayed from the starting position, because SAN depends on the position a move is played in: whether it
     * captures, checks, or needs to tell two pieces apart.
     */
    public List<PlayedMove> playedMoves() {
        List<PlayedMove> played = new ArrayList<>(moves.size());
        Position position = Position.starting();
        for (GameMove gameMove : moves) {
            Move move = gameMove.move();
            String san = San.of(position, move);
            position = position.play(move);
            played.add(new PlayedMove(gameMove.ply(), move.toString(), san, Fen.toFen(position)));
        }
        return List.copyOf(played);
    }

    /**
     * Returns the move played last, or empty before the first move.
     */
    public Optional<Move> lastMove() {
        return moves.isEmpty() ? Optional.empty() : Optional.of(moves.getLast().move());
    }

    /**
     * Returns whether this is a friend game that still lacks its second player. No moves can be played until it has
     * both (ADR 0015).
     */
    public boolean waitingForOpponent() {
        return mode == GameMode.FRIEND && players.size() < 2;
    }

    /**
     * Returns the account that plays this color: in a solo game the owner, who plays both; in a friend game the
     * player of this color, or nothing while that seat is free.
     */
    public Optional<User> playerOf(Color color) {
        return players.stream()
                .filter(player -> player.plays(color))
                .map(Player::user)
                .findFirst();
    }

    /**
     * Returns the players who have joined, as an unmodifiable list. A solo game has one, its owner.
     */
    public List<Player> players() {
        return List.copyOf(players);
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }
}
