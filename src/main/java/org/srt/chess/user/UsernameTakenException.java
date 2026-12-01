package org.srt.chess.user;

/**
 * Thrown when someone signs up with a username that an account already has, in any letter case.
 * {@link UserExceptionHandler} turns it into a 409.
 */
class UsernameTakenException extends RuntimeException {

    UsernameTakenException(String username) {
        super("The username " + username + " is taken");
    }
}
