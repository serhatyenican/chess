package org.srt.chess.game.exception;

import java.util.UUID;

/**
 * Thrown when a draw offer can't be made, withdrawn, declined or accepted in the game's current state, for example
 * because there is no open offer or one is already open (ADR 0017). {@link org.srt.chess.game.api.GameExceptionHandler}
 * turns it into a 409. A game that has ended is a {@link GameOverException} instead.
 */
public class DrawOfferException extends TitledException {

    private DrawOfferException(UUID id, String reason) {
        super("Draw offer", "Game " + id + " " + reason);
    }

    public static DrawOfferException soloGame(UUID id) {
        return new DrawOfferException(id, "is a solo game, which has no draw offers");
    }

    public static DrawOfferException alreadyOffered(UUID id) {
        return new DrawOfferException(id, "already has your draw offer");
    }

    public static DrawOfferException offeredByOpponent(UUID id) {
        return new DrawOfferException(id, "already has a draw offer from your opponent: accept it with "
                + "{\"status\": \"DRAW_AGREED\"}");
    }

    public static DrawOfferException noOffer(UUID id) {
        return new DrawOfferException(id, "has no open draw offer");
    }

    public static DrawOfferException ownOffer(UUID id) {
        return new DrawOfferException(id, "has only your own draw offer, which your opponent must accept");
    }
}
