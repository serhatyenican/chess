package org.srt.chess.user;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Returns whether an account has this username, in any letter case. Written with {@code lower()} like the unique
     * index, so the index answers it; Spring Data's derived {@code ...IgnoreCase} would use {@code upper()}.
     */
    @Query("select count(u) > 0 from User u where lower(u.username) = lower(:username)")
    boolean existsByUsernameInAnyCase(String username);
}
