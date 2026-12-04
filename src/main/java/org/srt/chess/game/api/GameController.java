package org.srt.chess.game.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.srt.chess.game.GameListResponse;
import org.srt.chess.game.GameMode;
import org.srt.chess.game.GameResponse;
import org.srt.chess.game.GameService;
import org.srt.chess.game.clock.TimeControl;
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
 * Every endpoint needs login (ADR 0019), and the logged-in user is who the game's rules ask about: whether they are a
 * player, and which side they play (ADR 0020). A logged-in user who may not make a change gets 403; 401 is left to
 * Spring Security, for a request without login.
 * <p>
 * The OpenAPI annotations (ADR 0012) add only what springdoc can't see in the code: the 201 and {@code Location} of
 * {@link #start}, and the error answers, which come from the exception handler.
 */
@Tag(name = "Games", description = "List your games, start a game, open it again, play moves, leave it")
@RestController
@RequestMapping("/api/games")
class GameController {

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private static final int MAX_PAGE_SIZE = 100;

    private final GameService gameService;

    GameController(GameService gameService) {
        this.gameService = gameService;
    }

    /**
     * Starts a game. Answers 201 with the game, and its URL in the {@code Location} header.
     * <p>
     * The body is optional, so a request without one starts a solo game, owned by the caller. A friend game names its
     * opponent, the only user who may join it (ADR 0021), e.g. {@code {"mode": "FRIEND", "opponent": "anna"}}: the
     * caller becomes its first player, and the answer carries their color. It may have a time control, e.g.
     * {@code "timeControl": {"minutes": 3, "incrementSeconds": 2}} (ADR 0018).
     */
    @Operation(summary = "Start a game", description = "Without a body, starts a solo game. With "
            + "`{\"mode\": \"FRIEND\", \"opponent\": \"anna\"}`, starts a game that only that user may join: the "
            + "caller becomes the first player and gets `yourColor`. A friend game may have a `timeControl`; without "
            + "one it has no time limit.")
    @ApiResponse(responseCode = "201", description = "The new game",
            headers = @Header(name = "Location", description = "The game's URL",
                    schema = @Schema(type = "string", format = "uri")),
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "An unknown mode, another field in the body, a time control "
            + "that isn't one of the allowed ones or lacks a field, a friend game without an opponent, an opponent "
            + "that can't be a username, or a time control or an opponent on a solo game",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "No user has the opponent's username, or it is the caller's own",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    ResponseEntity<GameResponse> start(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody(required = false) StartGameRequest request) {
        GameMode mode = Optional.ofNullable(request).map(StartGameRequest::mode).orElse(GameMode.SOLO);
        TimeControl timeControl = Optional.ofNullable(request).map(StartGameRequest::timeControl).orElse(null);
        String opponent = Optional.ofNullable(request).map(StartGameRequest::opponent).orElse(null);
        GameResponse game = gameService.start(user.id(), mode, timeControl, opponent);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(game.id())
                .toUri();
        return ResponseEntity.created(location).body(game);
    }

    /**
     * Returns a page of the caller's games (#207): the games they play, not the ones they are only invited to. Ongoing
     * games come first, then the one that changed last first. The order is fixed, so there is no {@code sort} parameter.
     * <p>
     * Page and size are plain parameters with limits instead of a Spring Data {@code Pageable}: that would also take a
     * {@code sort}, and springdoc would document it too. A page or size out of range answers 400.
     */
    @Operation(summary = "List my games", description = "The games the caller plays, ongoing first, then the one that "
            + "changed last first. `hasMore` says whether the next page has more.")
    @ApiResponse(responseCode = "200", description = "A page of the caller's games")
    @ApiResponse(responseCode = "400", description = "A page below 0, or a size outside 1 to " + MAX_PAGE_SIZE,
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    GameListResponse list(@AuthenticationPrincipal AuthenticatedUser user,
            @Parameter(description = "The number of the page, 0 for the first")
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @Parameter(description = "The number of games per page")
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return gameService.list(user.id(), page, size);
    }

    /**
     * Returns the game, so its link opens it again, also from another device. Only its players and its invited user
     * may read it, whatever its status (ADR 0021); {@code youPlay} and {@code yourColor} say whether and which side
     * the caller plays. An unknown id answers 404 before anyone is refused: ids are random, so that reveals nothing.
     */
    @Operation(summary = "Get a game", description = "Only the game's players and its invited user may see it. "
            + "`youPlay` says whether the caller is a player of the game, `yourColor` which side they play in a "
            + "friend game.")
    @ApiResponse(responseCode = "200", description = "The game")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is neither a player of the game nor its invited user",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    GameResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return gameService.get(user.id(), id);
    }

    /**
     * Joins a friend game as its second player, with the color that is still free. Answers 201 with the game, including
     * the new player's color. A player gets no URL of its own, so there is no {@code Location} header.
     */
    @Operation(summary = "Join a friend game", description = "Makes the caller the second player. The answer carries "
            + "their `yourColor`. The creator can't join their own game, and a game with an invited user only that "
            + "user may join.")
    @ApiResponse(responseCode = "201", description = "The game, now with both players",
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The game is meant for another user", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that already has both players or has "
            + "ended, the caller's own game, or another request changed it first", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/players")
    ResponseEntity<GameResponse> join(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(gameService.join(user.id(), id));
    }

    /**
     * Plays a move, e.g. {@code {"move": "e7e8q"}}, and answers 201 with the updated game. A move gets no URL of its
     * own, so there is no {@code Location} header.
     * <p>
     * Only a player may move: the owner of a solo game, or the player of the side to move in a friend game. The errors are checked in this order, first the
     * request, then who the caller is, then the game:
     * <ul>
     *   <li>400: the id is not a UUID, or the move is blank</li>
     *   <li>404: no game with this id</li>
     *   <li>400: the move is not a move, such as {@code "e9"}</li>
     *   <li>403: the caller is not one of the game's players</li>
     *   <li>409: the game has ended, or a friend game still waits for its second player</li>
     *   <li>403: a friend game, and it is the other player's turn</li>
     *   <li>422: the move is not legal in this position</li>
     * </ul>
     * "Waiting" comes before "your turn": while a game waits, its creator is the only player, and "waiting" tells them
     * more than "not your turn" would.
     */
    @Operation(summary = "Play a move", description = "Only the owner of a solo game, or the player to move in a "
            + "friend game, may move.")
    @ApiResponse(responseCode = "201", description = "The game after the move")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID, or the move is blank or not a move",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not one of the game's players, or it is the other "
            + "player's turn",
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
    GameResponse play(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody PlayMoveRequest request) {
        return gameService.play(user.id(), id, request.move());
    }

    /**
     * Takes back the last move of a solo game, and answers 200 with the game as it was before that move (#176). The
     * move is named by its number, its ply (1 for White's first move), and must be the last one: a request sent twice
     * takes back only one move, and the second one is refused. A solo game that ended in checkmate or stalemate goes
     * on again. The errors, in the order they are checked:
     * <ul>
     *   <li>400: the id is not a UUID, or the ply not a number</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a friend game</li>
     *   <li>403: the caller is not the game's owner</li>
     *   <li>409: a game that was left</li>
     *   <li>404: the game has no move with this number</li>
     *   <li>409: the move is not the last one, or another request changed the game first</li>
     * </ul>
     */
    @Operation(summary = "Take back the last move of a solo game", description = "The move is named by its number "
            + "(1 for White's first move) and must be the last one, so a repeated request takes back only one move. "
            + "A solo game that ended in checkmate or stalemate goes on again. Only the game's owner may.")
    @ApiResponse(responseCode = "200", description = "The game as it was before the move")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID, or the ply not a number",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not the game's owner",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id, or no move with this number",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A friend game, a game that was left, a move that is not the "
            + "last one, or another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}/moves/{ply}")
    GameResponse undo(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @PathVariable int ply) {
        return gameService.undo(user.id(), id, ply);
    }

    /**
     * Changes the game's status, and answers 200 with the updated game.
     * <p>
     * Although {@code PATCH} looks like a generic update, only four changes of a game in progress are allowed (ADR
     * 0010, ADR 0017, ADR 0021):
     * <ul>
     *   <li>{@code {"status": "LEFT"}} ends the game without a winner. The owner may leave a solo game; in a friend
     *   game, the player may leave while it still waits for the second one.</li>
     *   <li>{@code {"status": "RESIGNED"}} ends a friend game with both players: the caller resigns and the other
     *   player wins.</li>
     *   <li>{@code {"status": "DRAW_AGREED"}} accepts the opponent's open draw offer in a friend game: it ends without
     *   a winner.</li>
     *   <li>{@code {"status": "DECLINED"}} declines an invite: the invited user ends the friend game that waits for
     *   them, without a winner.</li>
     * </ul>
     * The game then has no legal moves, and its link still shows it. The errors are checked in this order, first the
     * request, then who the caller is, then the game:
     * <ul>
     *   <li>400: a missing or unknown status, or any other field in the body</li>
     *   <li>422: any other status, such as {@code CHECKMATE}, since the other endings come from playing moves</li>
     *   <li>404: no game with this id</li>
     *   <li>422: resigning or agreeing to a draw in a solo game, which has no opponent</li>
     *   <li>403: the caller is not one of the game's players, or declines a game they aren't invited to</li>
     *   <li>409: the game has already ended</li>
     *   <li>422: leaving or declining a friend game with both players, which must be resigned instead</li>
     *   <li>409: resigning a friend game that still waits for its second player</li>
     *   <li>409: agreeing to a draw without an open offer from the opponent</li>
     * </ul>
     */
    @Operation(summary = "Leave, resign, agree to a draw or decline an invite", description = "`{\"status\": "
            + "\"LEFT\"}` leaves a solo game, or a friend game that still waits for its second player, without a "
            + "winner. `{\"status\": \"RESIGNED\"}` resigns a friend game with both players: the other player wins. "
            + "`{\"status\": \"DRAW_AGREED\"}` accepts the opponent's open draw offer. These need a player of the "
            + "game. `{\"status\": \"DECLINED\"}` lets the invited user decline a friend game that waits for them.")
    @ApiResponse(responseCode = "200", description = "The game, now ended with status LEFT, RESIGNED, DRAW_AGREED or "
            + "DECLINED")
    @ApiResponse(responseCode = "400", description = "A missing or unknown status, or another field in the body",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not one of the game's players, or declines a "
            + "game they aren't invited to",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The game has already ended, resigning a game that still waits "
            + "for its second player, agreeing to a draw without an open offer from the opponent, or another request "
            + "changed it first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "A status other than LEFT, RESIGNED, DRAW_AGREED and DECLINED, "
            + "resigning or agreeing to a draw in a solo game, or leaving or declining a friend game with both players",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/{id}")
    GameResponse changeStatus(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody ChangeGameRequest request) {
        return gameService.changeStatus(user.id(), id, request.status());
    }

    /**
     * Offers the opponent a draw, and answers 201 with the game, whose {@code drawOfferedBy} is now the caller's color
     * (ADR 0017). The offer gets no URL of its own beyond this one, so there is no {@code Location} header. The errors
     * are checked in this order:
     * <ul>
     *   <li>400: the id is not a UUID</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a solo game, which has no draw offers</li>
     *   <li>403: the caller is not one of the game's players</li>
     *   <li>409: the game has ended, still waits for its second player, or already has an open offer</li>
     * </ul>
     */
    @Operation(summary = "Offer a draw", description = "The offer stays open until the opponent accepts it with "
            + "`PATCH {\"status\": \"DRAW_AGREED\"}`, declines it, or plays a move, or until the caller withdraws "
            + "it. Only a player of the game may.")
    @ApiResponse(responseCode = "201", description = "The game, with the caller's open draw offer",
            content = @Content(schema = @Schema(implementation = GameResponse.class)))
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not one of the game's players",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that has ended or still waits for its "
            + "second player, an offer that is already open, or another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/draw-offer")
    @ResponseStatus(HttpStatus.CREATED)
    GameResponse offerDraw(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return gameService.offerDraw(user.id(), id);
    }

    /**
     * Removes the open draw offer, and answers 200 with the game, whose {@code drawOfferedBy} is now {@code null}. The
     * offerer withdraws the offer this way, and the other player declines it (ADR 0017). The errors are checked in
     * this order:
     * <ul>
     *   <li>400: the id is not a UUID</li>
     *   <li>404: no game with this id</li>
     *   <li>409: a solo game, which has no draw offers</li>
     *   <li>403: the caller is not one of the game's players</li>
     *   <li>409: the game has ended, or has no open offer</li>
     * </ul>
     */
    @Operation(summary = "Withdraw or decline a draw offer", description = "The offerer withdraws the open offer, "
            + "the other player declines it. Only a player of the game may.")
    @ApiResponse(responseCode = "200", description = "The game, without an open draw offer")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "The caller is not one of the game's players",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "No game with this id", content = @Content(
            mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A solo game, a game that has ended or has no open offer, or "
            + "another request changed the game first",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}/draw-offer")
    GameResponse cancelDrawOffer(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return gameService.cancelDrawOffer(user.id(), id);
    }
}
