package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * One move of a game as {@link GameResponse} lists it (#233): its number, the move in UCI for the board and in SAN for
 * reading, and the position after it, so the browser can show the board after any move without its own copy of the
 * rules.
 */
@Schema(description = "A move played in a game")
public record PlayedMove(
        @Schema(requiredMode = REQUIRED, description = "The move's number in the game, counted in half-moves: 1 is "
                + "White's first move, 2 Black's reply. Also the {ply} that takes a move back")
        int ply,

        @Schema(requiredMode = REQUIRED, description = "The move in UCI notation, such as \"e2e4\" or \"e7e8q\"")
        String uci,

        @Schema(requiredMode = REQUIRED, description = "The move in Standard Algebraic Notation, such as \"e4\", "
                + "\"Nbd7\", \"exd6\", \"O-O\", \"e8=Q+\" or \"Qxf7#\"")
        String san,

        @Schema(requiredMode = REQUIRED, description = "The position after the move, in FEN")
        String fen) {
}
