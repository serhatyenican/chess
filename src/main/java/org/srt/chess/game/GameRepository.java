package org.srt.chess.game;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameRepository extends JpaRepository<Game, UUID> {

    /**
     * Returns the ids of the games in progress whose running clock has reached zero at this moment (ADR 0018). The
     * index on {@code clock_deadline} covers only running clocks, so this stays cheap however many games are stored.
     */
    @Query("select g.id from Game g where g.status = org.srt.chess.game.GameStatus.IN_PROGRESS "
            + "and g.clock.clockDeadline <= :now")
    List<UUID> findIdsOutOfTime(Instant now);

    /**
     * Returns a page of this user's games as summaries (#207): the games in progress first, then the one that changed
     * last first. The id breaks ties, so the order is the same on every page.
     * <p>
     * One query builds the summaries, opponent's username included: loading the games as entities would load each
     * game's players and their users one query at a time. {@code me} is the user's own seat, {@code other} the other
     * seat of a friend game, missing in a solo game and while a friend game waits for its second player. The index on
     * {@code players (user_id)} finds the seats. {@code invited} is the user a friend game is meant for (ADR 0021),
     * missing in a solo game.
     * <p>
     * The pageable must be unsorted: its sort would be appended after the fixed order.
     */
    @Query("""
            select new org.srt.chess.game.GameSummary(g.id, g.mode, otherUser.username, invited.username, me.color,
                    g.clock.initialSeconds, g.clock.incrementSeconds, g.status, g.winner, g.updatedAt)
            from Player me
            join me.game g
            left join g.players other on other.id <> me.id
            left join other.user otherUser
            left join g.invitedUser invited
            where me.user.id = :userId
            order by case when g.status = org.srt.chess.game.GameStatus.IN_PROGRESS then 0 else 1 end,
                    g.updatedAt desc, g.id
            """)
    Slice<GameSummary> findSummaries(UUID userId, Pageable pageable);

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
            select new org.srt.chess.game.Invite(g.id, creator.username, g.clock.initialSeconds,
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
