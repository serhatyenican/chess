package org.srt.chess.game.invite;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.srt.chess.user.AuthenticatedUser;

/**
 * The games you are invited to (#225, ADR 0021), for the list on the start page. There is no push and no
 * notification: the start page loads them. It only maps HTTP to {@link InviteService}. Like every endpoint it needs
 * login; without login Spring Security answers 401.
 */
@Tag(name = "Invites", description = "The games that wait for you to join them")
@RestController
@RequestMapping("/api/invites")
class InviteController {

    private final InviteService inviteService;

    InviteController(InviteService inviteService) {
        this.inviteService = inviteService;
    }

    @Operation(summary = "List my invites", description = "The friend games started for the caller that still wait "
            + "for them to join, the newest first, at most " + InviteService.MAX_INVITES + ".")
    @ApiResponse(responseCode = "200", description = "The caller's invites, empty if there are none")
    @GetMapping
    InviteListResponse invites(@AuthenticationPrincipal AuthenticatedUser user) {
        return inviteService.invites(user.id());
    }
}
