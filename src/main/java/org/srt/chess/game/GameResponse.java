package org.srt.chess.game;

import io.swagger.v3.oas.annotations.media.Schema;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.engine.Position;
import org.srt.chess.game.clock.GameClock;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * A game as every game endpoint returns it.
 * <p>
 * The board draws the position from the FEN and highlights {@code lastMove}; {@code moves} lists every move played so
 * far, for the move list and for stepping through the game (#233).
 * <p>
 * Every field is always in the JSON, also when it is {@code null}, so each is marked as required in the OpenAPI spec
 * (ADR 0012). Without that, the generated TypeScript types would make every field optional.
 * <p>
 * The fields are described in their {@code @Schema} annotations instead of {@code @param} tags, so the text reaches
 * the spec, Swagger UI and the frontend's generated types.
 */
public record GameResponse(
        @Schema(requiredMode = REQUIRED, description = "The game's id, also the last part of its URL")
        UUID id,

        @Schema(requiredMode = REQUIRED, description = "Goes up with every change to the game (a join, a move, "
                + "a draw offer, ending it), so of two answers about the same game, the one with the higher version is "
                + "newer. Only meant for that comparison, not as a move number")
        long version,

        @Schema(requiredMode = REQUIRED, description = "The current position in FEN")
        String fen,

        @Schema(requiredMode = REQUIRED, description = "Whose turn it is, read from the FEN")
        Color sideToMove,

        @Schema(requiredMode = REQUIRED, description = "Whether the side to move is in check")
        boolean check,

        @Schema(requiredMode = REQUIRED, description = "Whether the game goes on, and if not, how it ended")
        GameStatus status,

        @Schema(requiredMode = REQUIRED, description = "Who plays the game: one person moving both sides, or two "
                + "players on their own devices")
        GameMode mode,

        @Schema(requiredMode = REQUIRED, description = "Whether a friend game still waits for its second player; "
                + "no moves can be played until it has joined. Always false for a solo game")
        boolean waitingForOpponent,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The username of the player who plays "
                + "White: in a solo game its owner, who plays both sides; in a friend game null while that seat is "
                + "free")
        String whitePlayer,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The username of the player who plays "
                + "Black: in a solo game its owner, who plays both sides; in a friend game null while that seat is "
                + "free")
        String blackPlayer,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The username of the user this friend game "
                + "is meant for, the only one who may join it; it stays set after they have joined. Null in a solo "
                + "game")
        String invitedUser,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The winner of a checkmate, a "
                + "resignation or a timeout (the other side ran out of time), otherwise null")
        Color winner,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The player who offers a draw that the other "
                + "hasn't answered yet, otherwise null. A move by the other player answers it too")
        Color drawOfferedBy,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The time control of a timed friend game, "
                + "otherwise null: the game has no time limit")
        TimeControl timeControl,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "White's time left in milliseconds, as of "
                + "the moment of this answer; null without a time limit")
        Long whiteTimeLeftMs,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "Black's time left in milliseconds, as of "
                + "the moment of this answer; null without a time limit")
        Long blackTimeLeftMs,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The side whose clock is running, so the "
                + "browser counts it down from the moment the answer arrives. Null without a time limit, before "
                + "White's first move, and once the game has ended")
        Color runningClock,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The move played last, in UCI notation such "
                + "as \"e2e4\" or \"e7e8q\", so the board can highlight it; null before the first move")
        String lastMove,

        @Schema(requiredMode = REQUIRED, description = "Every move played so far, in order, each in UCI and SAN and "
                + "with the position after it; empty before the first move")
        List<PlayedMove> moves,

        @Schema(requiredMode = REQUIRED, description = "The moves the side to move can play, in UCI notation such as "
                + "\"e7e8q\", so the board needs no copy of the rules; empty while the game waits for the opponent and "
                + "once it has ended")
        List<String> legalMoves,

        @Schema(requiredMode = REQUIRED, nullable = true, description = "The color the logged-in user plays in "
                + "this friend game; null in a solo game, whose owner plays both sides, in the answer to the invited "
                + "user's decline, and in every pushed update")
        Color yourColor,

        @Schema(requiredMode = REQUIRED, description = "Whether the logged-in user is a player of this game: its "
                + "owner, or a player of a friend game. False in the answer to the invited user's decline, and in "
                + "every pushed update, which is the same for everyone; keep the value from the last REST answer")
        boolean youPlay) {

    /**
     * Returns the game as nobody's own view: no color, not a player. Pushed updates use it, because every subscriber
     * gets the same message (ADR 0016); each browser reads its own view with {@code GET}.
     * <p>
     * Every answer takes the moment it describes: the running clock's time left is computed for it (ADR 0018).
     */
    static GameResponse of(Game game, Instant now) {
        return of(game, now, null, false);
    }

    /**
     * Returns the game for the logged-in user with this id: {@code yourColor} and {@code youPlay} say whether and
     * which side they play (ADR 0020).
     */
    static GameResponse forCaller(Game game, UUID userId, Instant now) {
        return of(game, now, game.colorOf(userId).orElse(null), game.isPlayer(userId));
    }

    private static GameResponse of(Game game, Instant now, Color yourColor, boolean youPlay) {
        Position position = Fen.parse(game.fen());
        List<String> legalMoves = game.status() == GameStatus.IN_PROGRESS && !game.waitingForOpponent()
                ? position.legalMoves().stream().map(Move::toString).toList()
                : List.of();
        Optional<GameClock> clock = game.clock();
        return new GameResponse(
                game.id(),
                game.version(),
                game.fen(),
                position.sideToMove(),
                position.isInCheck(),
                game.status(),
                game.mode(),
                game.waitingForOpponent(),
                game.playerOf(Color.WHITE).map(User::username).orElse(null),
                game.playerOf(Color.BLACK).map(User::username).orElse(null),
                game.invitedUser().map(User::username).orElse(null),
                game.winner().orElse(null),
                game.drawOfferedBy().orElse(null),
                clock.map(GameClock::timeControl).orElse(null),
                clock.map(c -> c.timeLeftMs(Color.WHITE, position.sideToMove(), now)).orElse(null),
                clock.map(c -> c.timeLeftMs(Color.BLACK, position.sideToMove(), now)).orElse(null),
                clock.flatMap(c -> c.running(position.sideToMove())).orElse(null),
                game.lastMove().map(Move::toString).orElse(null),
                game.playedMoves(),
                legalMoves,
                yourColor,
                youPlay);
    }
}
