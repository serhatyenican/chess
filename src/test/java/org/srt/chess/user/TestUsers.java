package org.srt.chess.user;

/**
 * Accounts for tests outside the user package, whose constructor they can't call. Each call makes a new account with a
 * new id. Tests that store games must also store their users, because a player references its user.
 */
public final class TestUsers {

    /**
     * The password hash of every test user: a valid bcrypt hash isn't needed, since these users never log in.
     */
    private static final String PASSWORD_HASH = "{noop}not used";

    private TestUsers() {
    }

    /**
     * Returns a new, not yet saved account with this username.
     */
    public static User user(String username) {
        return new User(username, PASSWORD_HASH);
    }
}
