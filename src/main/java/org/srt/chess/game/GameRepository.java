package org.srt.chess.game;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface GameRepository extends JpaRepository<Game, UUID> {

    /**
     * Finds a game and increases its version when the transaction commits, even if the game's own row didn't change.
     * <p>
     * Joining only adds a row to {@code players}, which on its own leaves the version as it is. Without the increase,
     * a Join racing a Leave would both succeed, and the ended game would get a second player. With it, whichever
     * comes second fails the version check (ADR 0011).
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    Optional<Game> findWithVersionIncrementById(UUID id);
}
