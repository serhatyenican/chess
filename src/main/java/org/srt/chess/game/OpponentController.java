package org.srt.chess.game;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.srt.chess.user.AuthenticatedUser;

/**
 * The people you played (#210, ADR 0021), so the start page can offer them as opponents for a new game. It only maps
 * HTTP to {@link GameService}. Like every endpoint it needs login; without login Spring Security answers 401.
 */
@Tag(name = "Opponents", description = "The people you played, to invite again")
@RestController
@RequestMapping("/api/opponents")
class OpponentController {

    private final GameService gameService;

    OpponentController(GameService gameService) {
        this.gameService = gameService;
    }

    @Operation(summary = "List my recent opponents", description = "The users the caller played a friend game with, "
            + "each once, the most recent first, at most " + GameService.MAX_RECENT_OPPONENTS + ".")
    @ApiResponse(responseCode = "200", description = "The caller's recent opponents, empty if there are none")
    @GetMapping
    OpponentListResponse recentOpponents(@AuthenticationPrincipal AuthenticatedUser user) {
        return gameService.recentOpponents(user.id());
    }
}
