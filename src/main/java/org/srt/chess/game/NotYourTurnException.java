package org.srt.chess.game;

import org.srt.chess.engine.Color;

import java.util.UUID;

/**
 * Thrown when a player of a friend game tries to move while it is the other player's turn.
 * {@link GameExceptionHandler} turns it into a 403: the caller is a player, but not the one who may move now.
 */
class NotYourTurnException extends TitledException {

    NotYourTurnException(UUID id, Color sideToMove) {
        super("Not your turn", "It is " + sideToMove + "'s turn in game " + id);
    }
}
