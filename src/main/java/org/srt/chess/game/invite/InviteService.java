package org.srt.chess.game.invite;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * The invites waiting for a user and the opponents they played (ADR 0021), for the start page. It only reads: joining,
 * declining and cancelling an invite change the game, so they are {@code GameService}'s.
 */
@Service
@Transactional(readOnly = true)
class InviteService {

    /**
     * How many recent opponents {@link #recentOpponents} returns: enough to pick from on the start page.
     */
    static final int MAX_RECENT_OPPONENTS = 10;

    /**
     * How many invites {@link #invites} returns: the start page shows them without paging.
     */
    static final int MAX_INVITES = 20;

    private final InviteRepository inviteRepository;

    InviteService(InviteRepository inviteRepository) {
        this.inviteRepository = inviteRepository;
    }

    /**
     * Returns the users this user played a friend game with, the most recent first, at most
     * {@value #MAX_RECENT_OPPONENTS} (#210).
     */
    OpponentListResponse recentOpponents(UUID userId) {
        List<Opponent> opponents = inviteRepository.findRecentOpponents(userId, Limit.of(MAX_RECENT_OPPONENTS)).stream()
                .map(Opponent::new)
                .toList();
        return new OpponentListResponse(opponents);
    }

    /**
     * Returns the friend games that wait for this user to join them, the newest first, at most
     * {@value #MAX_INVITES} (#225).
     */
    InviteListResponse invites(UUID userId) {
        return new InviteListResponse(inviteRepository.findInvites(userId, Limit.of(MAX_INVITES)));
    }
}
