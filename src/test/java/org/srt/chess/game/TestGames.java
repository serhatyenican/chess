package org.srt.chess.game;

import org.srt.chess.engine.Color;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.user.User;

/**
 * Friend games for unit and repository tests, not yet saved. Every such test makes its friend games here, so that a
 * change to {@link Game#startFriendGame(User)} changes only this class.
 * <p>
 * Every friend game is for one named opponent, the only user who may join it (ADR 0021). The seats are taken with
 * {@link Game#addPlayer}, so each player gets the color the test asks for; tests about joining call {@link Game#join}
 * on a {@link #waitingFriendGame}.
 */
public final class TestGames {

    private TestGames() {
    }

    /**
     * Returns a friend game without a time limit in which the creator has taken a seat, waiting for its opponent.
     *
     * @param creator      the user who started the game
     * @param creatorColor the creator's color
     * @param opponent     the user the game is meant for, its invited user, who hasn't joined
     */
    public static Game waitingFriendGame(User creator, Color creatorColor, User opponent) {
        return waitingFriendGame(creator, creatorColor, opponent, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) in which the creator has taken a seat,
     * waiting for its opponent.
     */
    public static Game waitingFriendGame(User creator, Color creatorColor, User opponent, TimeControl timeControl) {
        Game game = friendGameWithoutPlayers(opponent, timeControl);
        game.addPlayer(creator, creatorColor);
        return game;
    }

    /**
     * Returns a friend game without a time limit with both seats taken, started by White for Black.
     */
    public static Game friendGame(User white, User black) {
        return friendGame(white, black, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) with both seats taken, started by White
     * for Black.
     */
    public static Game friendGame(User white, User black, TimeControl timeControl) {
        Game game = waitingFriendGame(white, Color.WHITE, black, timeControl);
        game.addPlayer(black, Color.BLACK);
        return game;
    }

    /**
     * Returns a friend game started by White for Black, which Black has joined. Unlike {@link #friendGame}, Black takes
     * the seat through {@link Game#join}, as in the app. For tests in other packages, which can't call {@code join}:
     * changing a game is {@code GameService}'s, which also stamps the time and announces the change.
     */
    public static Game joinedFriendGame(User white, User black) {
        Game game = waitingFriendGame(white, Color.WHITE, black);
        game.join(black);
        return game;
    }

    /**
     * Returns a friend game started by White for Black, which Black has declined (status {@code DECLINED}).
     */
    public static Game declinedFriendGame(User white, User black) {
        Game game = waitingFriendGame(white, Color.WHITE, black);
        game.decline(black.id());
        return game;
    }

    /**
     * Returns a friend game started by White for Black, which White has cancelled by leaving it before Black joined
     * (status {@code LEFT}).
     */
    public static Game cancelledFriendGame(User white, User black) {
        Game game = waitingFriendGame(white, Color.WHITE, black);
        game.leave(white.id());
        return game;
    }

    /**
     * Returns a friend game without a time limit and without players, for tests of the database's constraints, which
     * add or change rows themselves.
     *
     * @param opponent the user the game is meant for
     */
    public static Game friendGameWithoutPlayers(User opponent) {
        return friendGameWithoutPlayers(opponent, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) and without players.
     *
     * @param opponent the user the game is meant for
     */
    public static Game friendGameWithoutPlayers(User opponent, TimeControl timeControl) {
        return timeControl == null ? Game.startFriendGame(opponent) : Game.startFriendGame(timeControl, opponent);
    }
}
