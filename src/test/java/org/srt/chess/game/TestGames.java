package org.srt.chess.game;

import org.srt.chess.engine.Color;
import org.srt.chess.user.User;

/**
 * Friend games for unit and repository tests, not yet saved. Every such test makes its friend games here, so that a
 * change to {@link Game#startFriendGame()} (such as storing the invited user, #237) changes only this class.
 * <p>
 * The seats are taken with {@link Game#addPlayer}, so each player gets the color the test asks for; tests about
 * joining call {@link Game#join} on a {@link #waitingFriendGame}.
 */
final class TestGames {

    private TestGames() {
    }

    /**
     * Returns a friend game without a time limit in which the creator has taken a seat, waiting for its opponent.
     *
     * @param creator      the user who started the game
     * @param creatorColor the creator's color
     * @param opponent     the user the game is meant for, who hasn't joined
     */
    static Game waitingFriendGame(User creator, Color creatorColor, User opponent) {
        return waitingFriendGame(creator, creatorColor, opponent, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) in which the creator has taken a seat,
     * waiting for its opponent.
     */
    static Game waitingFriendGame(User creator, Color creatorColor, User opponent, TimeControl timeControl) {
        Game game = friendGameWithoutPlayers(opponent, timeControl);
        game.addPlayer(creator, creatorColor);
        return game;
    }

    /**
     * Returns a friend game without a time limit that only the invited user may join (ADR 0021), in which the creator
     * has taken a seat. Once every friend game names its opponent (#237), {@link #waitingFriendGame} does the same.
     */
    static Game invitingFriendGame(User creator, Color creatorColor, User invitedUser) {
        return invitingFriendGame(creator, creatorColor, invitedUser, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) that only the invited user may join, in
     * which the creator has taken a seat.
     */
    static Game invitingFriendGame(User creator, Color creatorColor, User invitedUser, TimeControl timeControl) {
        Game game = timeControl == null
                ? Game.startFriendGame(invitedUser)
                : Game.startFriendGame(timeControl, invitedUser);
        game.addPlayer(creator, creatorColor);
        return game;
    }

    /**
     * Returns a friend game without a time limit with both seats taken, started by White.
     */
    static Game friendGame(User white, User black) {
        return friendGame(white, black, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) with both seats taken, started by White.
     */
    static Game friendGame(User white, User black, TimeControl timeControl) {
        Game game = waitingFriendGame(white, Color.WHITE, black, timeControl);
        game.addPlayer(black, Color.BLACK);
        return game;
    }

    /**
     * Returns a friend game without a time limit and without players, for tests of the database's constraints, which
     * add or change rows themselves.
     *
     * @param opponent the user the game is meant for
     */
    static Game friendGameWithoutPlayers(User opponent) {
        return friendGameWithoutPlayers(opponent, null);
    }

    /**
     * Returns a friend game with this time control (or none if {@code null}) and without players.
     *
     * @param opponent the user the game is meant for
     */
    static Game friendGameWithoutPlayers(User opponent, TimeControl timeControl) {
        // Open games for now: the opponent becomes the invited user once every friend game needs one (#237).
        return timeControl == null ? Game.startFriendGame(null) : Game.startFriendGame(timeControl, null);
    }
}
