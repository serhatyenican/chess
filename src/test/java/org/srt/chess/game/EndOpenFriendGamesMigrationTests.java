package org.srt.chess.game;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the migration that ends the open friend games (V14, #237) on a database that holds games from before every
 * friend game needed an opponent, and checks that it ends only those still waiting for their second player.
 * <p>
 * Like {@link PlayersAreUsersMigrationTests}, it migrates a schema of its own, outside a transaction, and drops it
 * afterwards.
 */
@JdbcTest
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EndOpenFriendGamesMigrationTests {

    private static final String SCHEMA = "end_open_friend_games_migration";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbcClient;

    @AfterEach
    void dropSchema() {
        jdbcClient.sql("drop schema if exists " + SCHEMA + " cascade").update();
    }

    @Test
    void endsOnlyTheOpenFriendGamesThatStillWait() {
        migrateTo("13");
        UUID creator = user("creator");
        UUID other = user("other");
        UUID waitingOpen = game("FRIEND", null);
        player(waitingOpen, creator, "'WHITE'");
        UUID joinedOpen = game("FRIEND", null);
        player(joinedOpen, creator, "'WHITE'");
        player(joinedOpen, other, "'BLACK'");
        UUID waitingInvite = game("FRIEND", other);
        player(waitingInvite, creator, "'WHITE'");
        UUID solo = game("SOLO", null);
        player(solo, creator, "null");

        migrateTo("14");

        assertThat(status(waitingOpen)).isEqualTo("LEFT");
        assertThat(status(joinedOpen)).as("a game that was joined goes on").isEqualTo("IN_PROGRESS");
        assertThat(status(waitingInvite)).as("its invited user may still join").isEqualTo("IN_PROGRESS");
        assertThat(status(solo)).isEqualTo("IN_PROGRESS");
    }

    private UUID user(String username) {
        UUID id = UUID.randomUUID();
        jdbcClient.sql("insert into " + SCHEMA + ".users (id, username, password_hash, created_at) "
                        + "values (?, ?, 'hash', now())")
                .params(id, username).update();
        return id;
    }

    private UUID game(String mode, UUID invitedUser) {
        UUID id = UUID.randomUUID();
        jdbcClient.sql("insert into " + SCHEMA + ".games (id, status, mode, fen, version, created_at, updated_at, "
                        + "invited_user_id) values (?, 'IN_PROGRESS', ?, 'fen', 0, now(), now(), ?)")
                .params(id, mode, invitedUser).update();
        return id;
    }

    /**
     * Seats this user in the game; the color is SQL, so a solo game's owner can have none.
     */
    private void player(UUID game, UUID user, String color) {
        jdbcClient.sql("insert into " + SCHEMA + ".players (game_id, user_id, color, joined_at) "
                        + "values (?, ?, " + color + ", now())")
                .params(game, user).update();
    }

    private String status(UUID game) {
        return jdbcClient.sql("select status from " + SCHEMA + ".games where id = ?").params(game)
                .query(String.class).single();
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .target(version)
                .load()
                .migrate();
    }
}
