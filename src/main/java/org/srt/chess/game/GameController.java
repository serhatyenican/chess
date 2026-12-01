package org.srt.chess.game;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.srt.chess.user.AuthenticatedUser;

import java.net.URI;
import java.util.Optional;
import java.util.UUID;

/**
 * The game resource (ADR 0010). It only maps HTTP to {@link GameService} and back.
 * <p>
 * Errors are problem details. {@link GameExceptionHandler} maps the game's own errors. Spring MVC reports malformed
 * requests as 400 by itself: an id that is not a UUID, a missing body, or a blank {@code move}.
 * <p>
 * In a friend game, a player sends their token as {@code Authorization: Bearer <token>} (ADR 0015). The endpoints
 * that read it pass it on as an {@code Optional<PlayerToken>}, empty when there is none; solo games ignore it. In the
 * OpenAPI spec the header is the {@code playerToken} security scheme, not a parameter, because OpenAPI ignores a
 * parameter named {@code Authorization}.
 * <p>
 * The OpenAPI annotations (ADR 0012) add only what springdoc can't see in the code: the 201 and {@code Location} of
 * {@link #start}, and the error answers, which come from the exception handler.
 */
@Tag(name = "Games", description = "Start a game, open it again, play moves, leave it")
@RestController
@RequestMapping("/api/games")
class GameController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    /**
     * The name of the OpenAPI security scheme for player tokens, declared on {@code ChessApplication}.
     */
    static final String PLAYER_TOKEN = "playerToken";

    private final GameService gameService;

    GameController(GameService gameService) {
        this.gameService = gameService;
    }

    /**
     * Starts a game. Answers 201 with the game, and its URL in the {@code Location} header.
     * <p>
     * The body is optional, so the v1 frontend, which sends none, still starts a solo game. For
     * {@code {"mode": "FRIEND"}} the answer also carries the creator's color and token (ADR 0015). Because of the
     * token, the answer is marked {@code Cache-Control: no-store}, so no browser or proxy keeps a copy of it.
     * A friend game may have a time control, e.g. {@code {"mode": "FRIEND", "timeControl": {"minutes": 3,
     * "incrementSeconds": 2}}} (ADR 0018).
     */
    @Operation(summary = "Start a game", description = "Without a body, starts a solo game. With "
            + "`{\"mode\": \"FRIEND\"}`, the caller becomes the first player and gets `yourColor` and `playerToken`. "
            + "A friend game may have a `timeControl`; without one it has no time limit.")
    @ApiResponse(responseCode = "201", description = "The new game",
            headers = @Header(name = "Location", description = "The game's URL",
                    schema = @Schema(type = "string", format = "uri")),
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "An unknown mode, another field in the body, a time control "
            + "that isn't one of the allowed ones or lacks a field, or a time control on a solo game",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    ResponseEntity<GameResponse> start(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestBody(required = false) StartGameRequest request) {
        GameMode mode = Optional.ofNullable(request).map(StartGameRequest::mode).orElse(GameMode.SOLO);
        TimeControl timeControl = Optional.ofNullable(request).map(StartGameRequest::timeControl).orElse(null);
        GameResponse game = gameService.start(user.id(), mode, timeControl);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(game.id())
                .toUri();
        return ResponseEntity.created(location).cacheControl(CacheControl.noStore()).body(game);
    }

    /**
     * Returns the game, so its link opens it again, also after the browser was closed. Anyone with the link may read
     * it; with a player's token, {@code yourColor} says which side the caller plays.
     */
    @Operation(summary = "Get a game", description = "With a player's token, `yourColor` is that player's color.",
            security = @SecurityRequirement(name = PLAYER_TOKEN))
    @ApiResponse(responseCode = "200", description = "The game")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    GameResponse get(@PathVariable UUID id, @Parameter(hidden = true)
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return gameService.get(id, PlayerToken.fromHeader(authorization));
    }

    /**
     * Joins a friend game as its second player, with the color that is still free. Answers 201 with the game, including
     * the new player's color and token. Like the start answer, it is marked {@code Cache-Control: no-store} because of
     * the token. A player gets no URL of its own, so there is no {@code Location} header.
     */
    @Operation(summary = "Join a friend game", description = "Makes the caller the second player. The answer carries "
            + "`yourColor` and `playerToken`, which can't be read again.")
    @ApiResponse(responseCode = "201", description = "The game, now with both players",
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that already has both players or has "
            + "ended, the caller's own game, or another request changed it first", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/players")
    ResponseEntity<GameResponse> join(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(gameService.join(user.id(), id));
    }

    /**
     * Plays a move, e.g. {@code {"move": "e7e8q"}}, and answers 201 with the updated game. A move gets no URL of its
     * own, so there is no {@code Location} header.
     * <p>
     * In a friend game only the player of the side to move may move. The errors are checked in this order, first the
     * request, then who the caller is, then the game:
     * <ul>
     *   <li>400: the id is not a UUID, or the move is blank</li>
     *   <li>404: no game with this id</li>
     *   <li>400: the move is not a move, such as {@code "e9"}</li>
     *   <li>401: a friend game, and no token of one of its players</li>
     *   <li>409: the game has ended, or a friend game still waits for its second player</li>
     *   <li>403: a friend game, and it is the other player's turn</li>
     *   <li>422: the move is not legal in this position</li>
     * </ul>
     * "Waiting" comes before "your turn": while a game waits, only its creator holds a token, and "waiting" tells them
     * more than "not your turn" would.
     */
    @Operation(summary = "Play a move", description = "In a friend game, needs the token of the player to move.",
            security = @SecurityRequirement(name = PLAYER_TOKEN))
    @ApiResponse(responseCode = "201", description = "The game after the move")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID, or the move is blank or not a move",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "A friend game, and no token of one of its players",
            headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, description = "Bearer",
                    schema = @Schema(type = "string")),
            content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "A friend game, and it is the other player's turn",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The game has ended, a friend game still waits for its second "
            + "player, or another request changed it first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The move is not legal in this position", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/moves")
    @ResponseStatus(HttpStatus.CREATED)
    GameResponse play(@PathVariable UUID id, @Valid @RequestBody PlayMoveRequest request, @Parameter(hidden = true)
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return gameService.play(id, request.move(), PlayerToken.fromHeader(authorization));
    }

    /**
     * Takes back the last move of a solo game, and answers 200 with the game as it was before that move (#176). The
     * move is named by its number, its ply (1 for White's first move), and must be the last one: a request sent twice
     * takes back only one move, and the second one is refused. A solo game that ended in checkmate or stalemate goes
     * on again. The errors, in the order they are checked:
     * <ul>
     *   <li>400: the id is not a UUID, or the ply not a number</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a friend game, or a game that was left</li>
     *   <li>404: the game has no move with this number</li>
     *   <li>409: the move is not the last one, or another request changed the game first</li>
     * </ul>
     */
    @Operation(summary = "Take back the last move of a solo game", description = "The move is named by its number "
            + "(1 for White's first move) and must be the last one, so a repeated request takes back only one move. "
            + "A solo game that ended in checkmate or stalemate goes on again.")
    @ApiResponse(responseCode = "200", description = "The game as it was before the move")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID, or the ply not a number",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id, or no move with this number",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A friend game, a game that was left, a move that is not the "
            + "last one, or another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}/moves/{ply}")
    GameResponse undo(@PathVariable UUID id, @PathVariable int ply) {
        return gameService.undo(id, ply);
    }

    /**
     * Changes the game's status, and answers 200 with the updated game.
     * <p>
     * Although {@code PATCH} looks like a generic update, only three changes of a game in progress are allowed (ADR
     * 0010, ADR 0017):
     * <ul>
     *   <li>{@code {"status": "LEFT"}} ends the game without a winner. Anyone may leave a solo game; in a friend game,
     *   either player may leave while it still waits for the second one.</li>
     *   <li>{@code {"status": "RESIGNED"}} ends a friend game with both players: the caller resigns and the other
     *   player wins.</li>
     *   <li>{@code {"status": "DRAW_AGREED"}} accepts the opponent's open draw offer in a friend game: it ends without
     *   a winner.</li>
     * </ul>
     * The game then has no legal moves, and its link still shows it. The errors are checked in this order, first the
     * request, then who the caller is, then the game:
     * <ul>
     *   <li>400: a missing or unknown status, or any other field in the body</li>
     *   <li>422: any other status, such as {@code CHECKMATE}, since the other endings come from playing moves</li>
     *   <li>404: no game with this id</li>
     *   <li>422: resigning or agreeing to a draw in a solo game, which has no opponent</li>
     *   <li>401: a friend game, and no token of one of its players</li>
     *   <li>409: the game has already ended</li>
     *   <li>422: leaving a friend game with both players, which must be resigned instead</li>
     *   <li>409: resigning a friend game that still waits for its second player</li>
     *   <li>409: agreeing to a draw without an open offer from the opponent</li>
     * </ul>
     */
    @Operation(summary = "Leave, resign or agree to a draw", description = "`{\"status\": \"LEFT\"}` leaves a solo "
            + "game, or a friend game that still waits for its second player, without a winner. "
            + "`{\"status\": \"RESIGNED\"}` resigns a friend game with both players: the other player wins. "
            + "`{\"status\": \"DRAW_AGREED\"}` accepts the opponent's open draw offer. In a friend game, needs the "
            + "token of either player.", security = @SecurityRequirement(name = PLAYER_TOKEN))
    @ApiResponse(responseCode = "200", description = "The game, now ended with status LEFT, RESIGNED or DRAW_AGREED")
    @ApiResponse(responseCode = "400", description = "A missing or unknown status, or another field in the body",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "A friend game, and no token of one of its players",
            headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, description = "Bearer",
                    schema = @Schema(type = "string")),
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The game has already ended, resigning a game that still waits "
            + "for its second player, agreeing to a draw without an open offer from the opponent, or another request "
            + "changed it first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A status other than LEFT, RESIGNED and DRAW_AGREED, resigning or "
            + "agreeing to a draw in a solo game, or leaving a friend game with both players", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/{id}")
    GameResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody ChangeGameRequest request,
            @Parameter(hidden = true)
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return gameService.changeStatus(id, request.status(), PlayerToken.fromHeader(authorization));
    }

    /**
     * Offers the opponent a draw, and answers 201 with the game, whose {@code drawOfferedBy} is now the caller's color
     * (ADR 0017). The offer gets no URL of its own beyond this one, so there is no {@code Location} header. The errors
     * are checked in this order:
     * <ul>
     *   <li>400: the id is not a UUID</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a solo game, which has no draw offers</li>
     *   <li>401: no token of one of the game's players</li>
     *   <li>409: the game has ended, still waits for its second player, or already has an open offer</li>
     * </ul>
     */
    @Operation(summary = "Offer a draw", description = "The offer stays open until the opponent accepts it with "
            + "`PATCH {\"status\": \"DRAW_AGREED\"}`, declines it, or plays a move, or until the caller withdraws "
            + "it. Needs the token of either player.", security = @SecurityRequirement(name = PLAYER_TOKEN))
    @ApiResponse(responseCode = "201", description = "The game, with the caller's open draw offer",
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No token of one of the game's players",
            headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, description = "Bearer",
                    schema = @Schema(type = "string")),
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that has ended or still waits for its "
            + "second player, an offer that is already open, or another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/draw-offer")
    @ResponseStatus(HttpStatus.CREATED)
    GameResponse offerDraw(@PathVariable UUID id, @Parameter(hidden = true)
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return gameService.offerDraw(id, PlayerToken.fromHeader(authorization));
    }

    /**
     * Removes the open draw offer, and answers 200 with the game, whose {@code drawOfferedBy} is now {@code null}. The
     * offerer withdraws the offer this way, and the other player declines it (ADR 0017). The errors are checked in
     * this order:
     * <ul>
     *   <li>400: the id is not a UUID</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a solo game, which has no draw offers</li>
     *   <li>401: no token of one of the game's players</li>
     *   <li>409: the game has ended, or has no open offer</li>
     * </ul>
     */
    @Operation(summary = "Withdraw or decline a draw offer", description = "The offerer withdraws the open offer, "
            + "the other player declines it. Needs the token of either player.",
            security = @SecurityRequirement(name = PLAYER_TOKEN))
    @ApiResponse(responseCode = "200", description = "The game, without an open draw offer")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "No token of one of the game's players",
            headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, description = "Bearer",
                    schema = @Schema(type = "string")),
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that has ended or has no open offer, or "
            + "another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}/draw-offer")
    GameResponse cancelDrawOffer(@PathVariable UUID id, @Parameter(hidden = true)
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return gameService.cancelDrawOffer(id, PlayerToken.fromHeader(authorization));
    }
}
