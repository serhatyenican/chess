package org.srt.chess.game;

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
}
