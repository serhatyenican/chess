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
 * Runs the migration that makes players accounts (V9, ADR 0020) on a database that holds games from before v4, and
 * checks that it deletes them.
 * <p>
 * It migrates a schema of its own, step by step, so the schema the other tests use stays as it is. Flyway works on
 * its own connections, so this test doesn't run in a transaction: the old game must be committed before Flyway can
 * see it. The schema is dropped afterwards.
 */
@JdbcTest
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PlayersAreUsersMigrationTests {

    private static final String SCHEMA = "players_are_users_migration";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcClient jdbcClient;

    @AfterEach
    void dropSchema() {
        jdbcClient.sql("drop schema if exists " + SCHEMA + " cascade").update();
    }

    @Test
    void deletesTheGamesStoredBeforeAccounts() {
        migrateTo("8");
        UUID id = UUID.randomUUID();
        jdbcClient.sql("insert into " + SCHEMA + ".games (id, status, mode, fen, version, created_at, updated_at) "
                        + "values (?, 'IN_PROGRESS', 'FRIEND', 'fen', 0, now(), now())")
                .params(id).update();
        jdbcClient.sql("insert into " + SCHEMA + ".players (game_id, color, token_hash, joined_at) "
                        + "values (?, 'WHITE', 'hash', now())")
                .params(id).update();
        jdbcClient.sql("insert into " + SCHEMA + ".moves (game_id, ply, move, played_at) values (?, 1, 'e2e4', now())")
                .params(id).update();

        migrateTo("9");

        assertThat(count("games")).isZero();
        assertThat(count("players")).isZero();
        assertThat(count("moves")).isZero();
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .target(version)
                .load()
                .migrate();
    }

    private long count(String table) {
        return jdbcClient.sql("select count(*) from " + SCHEMA + "." + table).query(Long.class).single();
    }
}
