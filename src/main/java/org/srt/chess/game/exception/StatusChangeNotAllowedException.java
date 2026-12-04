package org.srt.chess.game.exception;

import org.srt.chess.game.GameStatus;

/**
 * Thrown when a request asks for a status change the rules don't allow: a status a client can never set, such as
 * {@code CHECKMATE}, which only comes from playing moves, or an allowed status in a game where it doesn't apply, such
 * as resigning a solo game. {@link org.srt.chess.game.api.GameExceptionHandler} turns it into a 422.
 */
public class StatusChangeNotAllowedException extends TitledException {

    private static final String TITLE = "Status change not allowed";

    public StatusChangeNotAllowedException(GameStatus requested) {
        this("The status can only be changed to LEFT, RESIGNED, DRAW_AGREED or DECLINED, not to " + requested);
    }

    /**
     * For an allowed status that doesn't apply to this game; the detail says why, and what to do instead.
     */
    public StatusChangeNotAllowedException(String detail) {
        super(TITLE, detail);
    }
}
