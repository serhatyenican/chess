package org.srt.chess.game.invite;

import org.srt.chess.game.Game;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Reads invites and recent opponents from the games and their players (ADR 0021). A second Spring Data repository of
 * {@link Game}, next to {@code GameRepository}, so these queries live with the invites and {@code game} needs nothing
 * from this package. It extends the plain {@link Repository}, so it offers only the queries below, not
 * {@code save} or {@code delete}: changing games stays with {@code GameService}.
 */
interface InviteRepository extends Repository<Game, UUID> {

    /**
     * Returns the usernames of the users this user played a friend game with (#210, ADR 0021), each once, the one whose
     * last shared game changed last first. Ties go by username, so the order is always the same.
     * <p>
     * Read from the seats, no list of its own: {@code me} is the user's seat, {@code other} the other seat of the same
     * game. The inner join on {@code other} leaves out solo games, which have one seat, and friend games still waiting
     * for their second player. "Last" is the game's {@code updatedAt}, the same moment "My games" sorts by, so whoever
     * you just finished a game with comes first.
     */
    @Query("""
            select otherUser.username
            from Player me
            join me.game g
            join g.players other on other.id <> me.id
            join other.user otherUser
            where me.user.id = :userId and g.mode = org.srt.chess.game.GameMode.FRIEND
            group by otherUser.id, otherUser.username
            order by max(g.updatedAt) desc, otherUser.username
            """)
    List<String> findRecentOpponents(UUID userId, Limit limit);

    /**
     * Returns the friend games that wait for this user to join them (#225, ADR 0021), the newest first. The id breaks
     * ties, so the order is always the same.
     * <p>
     * A game waits for them while it is meant for them, is in progress and has only its creator as a player, so the
     * join on {@code players} finds the creator. Joining (a second player), cancelling ({@code LEFT}) and declining
     * ({@code DECLINED}, #226) each end that. The partial index on {@code invited_user_id} of games in progress finds
     * them.
     */
    @Query("""
            select new org.srt.chess.game.invite.Invite(g.id, creator.username, g.clock.initialSeconds,
                    g.clock.incrementSeconds, g.createdAt)
            from Game g
            join g.players p
            join p.user creator
            where g.invitedUser.id = :userId
                    and g.status = org.srt.chess.game.GameStatus.IN_PROGRESS
                    and size(g.players) = 1
            order by g.createdAt desc, g.id
            """)
    List<Invite> findInvites(UUID userId, Limit limit);
}
