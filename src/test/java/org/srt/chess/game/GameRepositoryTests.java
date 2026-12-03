package org.srt.chess.game;

import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Fen;
import org.srt.chess.engine.Move;
import org.srt.chess.user.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.srt.chess.user.TestUsers.user;

/**
 * Saves and loads games against a Testcontainers Postgres with the Flyway schema. {@code @DataJpaTest} starts only
 * JPA, Flyway and the database, and rolls back each test's transaction at the end.
 * <p>
 * Most tests flush and clear the persistence context before loading, so the game really comes from the database and
 * not from Hibernate's cache of the objects it already knows.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class GameRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    GameRepository gameRepository;

    @Autowired
    TestEntityManager entityManager;

    private final User owner = user("owner");

    private final User white = user("white");

    private final User black = user("black");

    /**
     * Stores the users first: a player references its user.
     */
    @BeforeEach
    void saveUsers() {
        List.of(owner, white, black).forEach(entityManager::persist);
    }

    @Test
    void newGameIsInProgressInTheStartingPosition() {
        Game game = Game.start(owner);

        assertThat(game.id()).isNotNull();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.mode()).isEqualTo(GameMode.SOLO);
        assertThat(game.winner()).isEmpty();
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.moves()).isEmpty();
        assertThat(game.players()).extracting(Player::user, Player::color).containsExactly(tuple(owner, null));
    }

    @Test
    void newFriendGameIsInProgressWithoutPlayers() {
        Game game = TestGames.friendGameWithoutPlayers(black);

        assertThat(game.id()).isNotNull();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(game.mode()).isEqualTo(GameMode.FRIEND);
        assertThat(game.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(game.players()).isEmpty();
    }

    @Test
    void savesANewGameWithoutCopyingIt() {
        Game game = Game.start(owner);

        // save() returns the same object only if it inserts the game (persist). If it took the game for an existing
        // one, it would merge it and return a copy. This pins the Long version in Game (ADR 0011).
        assertThat(gameRepository.save(game)).isSameAs(game);
    }

    @Test
    void loadsASavedGameWithItsMovesInPlyOrder() {
        Game game = Game.start(owner);
        game.addMove(Move.of("e2e4"));
        game.addMove(Move.of("e7e5"));
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();

        assertThat(loaded).isNotSameAs(game);
        assertThat(loaded.status()).isEqualTo(GameStatus.IN_PROGRESS);
        assertThat(loaded.mode()).isEqualTo(GameMode.SOLO);
        assertThat(loaded.players())
                .extracting(player -> player.user().id(), Player::color)
                .containsExactly(tuple(owner.id(), null));
        assertThat(loaded.winner()).isEmpty();
        assertThat(loaded.fen()).isEqualTo(Fen.STARTING_POSITION);
        assertThat(loaded.createdAt()).isNotNull();
        assertThat(loaded.updatedAt()).isNotNull();
        assertThat(loaded.moves())
                .extracting(GameMove::ply, GameMove::move)
                .containsExactly(
                        tuple(1, Move.of("e2e4")),
                        tuple(2, Move.of("e7e5")));
        assertThat(loaded.moves()).allSatisfy(move -> assertThat(move.playedAt()).isNotNull());
    }

    @Test
    void loadsAResignedGameWithItsWinner() {
        Game game = TestGames.friendGame(white, black);
        game.resign(white.id(), NOW);
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();

        assertThat(loaded.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(loaded.winner()).contains(Color.BLACK);
    }

    @Test
    void loadsASavedFriendGameWithItsPlayers() {
        Game game = TestGames.friendGame(white, black);
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();

        assertThat(loaded.mode()).isEqualTo(GameMode.FRIEND);
        assertThat(loaded.players())
                .extracting(Player::color, player -> player.user().id())
                .containsExactlyInAnyOrder(
                        tuple(Color.WHITE, white.id()),
                        tuple(Color.BLACK, black.id()));
        assertThat(loaded.players()).allSatisfy(player -> assertThat(player.joinedAt()).isNotNull());
    }

    @Test
    void loadsTheInvitedUserOfAFriendGame() {
        gameRepository.saveAndFlush(TestGames.invitingFriendGame(white, Color.WHITE, black));
        Game open = gameRepository.saveAndFlush(TestGames.waitingFriendGame(white, Color.WHITE, black));
        entityManager.clear();

        Game invited = gameRepository.findAll().stream()
                .filter(game -> game.invitedUser().isPresent())
                .findFirst().orElseThrow();
        assertThat(invited.invitedUser()).map(User::username).contains("black");
        assertThat(gameRepository.findById(open.id()).orElseThrow().invitedUser()).isEmpty();
    }

    @Test
    void rejectsASecondPlayerOfTheSameColor() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);
        gameRepository.saveAndFlush(game);

        // The same race as two people pressing "Join" at once: both see the color free, only one may get it.
        game.addPlayer(black, Color.WHITE);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("players_one_per_color");
    }

    @Test
    void rejectsASecondSeatForTheSameUser() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);
        gameRepository.saveAndFlush(game);

        game.addPlayer(white, Color.BLACK);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("players_one_seat_per_user");
    }

    @Test
    void rejectsASecondOwnerOfASoloGame() {
        Game game = gameRepository.saveAndFlush(Game.start(owner));

        assertThatThrownBy(() -> execute("insert into players (game_id, user_id, joined_at) values (?1, ?2, now())",
                game.id(), white.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("players_one_owner_per_game");
    }

    @Test
    void rejectsAPlayerWithoutAUser() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));

        assertThatThrownBy(() -> execute(
                "insert into players (game_id, color, joined_at) values (?1, 'WHITE', now())", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("\"user_id\"");
    }

    @Test
    void rejectsAJoinThatAnotherJoinStoredFirst() {
        Game started = TestGames.waitingFriendGame(white, Color.WHITE, black);
        gameRepository.saveAndFlush(started);
        entityManager.clear();
        Game game = gameRepository.findById(started.id()).orElseThrow();
        assertThat(game.waitingForOpponent()).isTrue();

        // Another Join stores its player first: both requests saw the game waiting, so both picked black.
        User other = entityManager.persist(user("other"));
        execute("insert into players (game_id, user_id, color, joined_at) values (?1, ?2, 'BLACK', now())",
                game.id(), other.id());

        game.join(black);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, exception ->
                        assertThat(GameExceptionHandler.violates(exception, GameExceptionHandler.ONE_PLAYER_PER_COLOR))
                                .as("recognized as a race by the exception handler")
                                .isTrue());
    }

    @Test
    void numbersTheMovesOfEachGameFromOne() {
        Game first = Game.start(owner);
        first.addMove(Move.of("e2e4"));
        Game second = Game.start(owner);
        second.addMove(Move.of("d2d4"));
        gameRepository.saveAndFlush(first);
        gameRepository.saveAndFlush(second);
        entityManager.clear();

        assertThat(gameRepository.findById(first.id()).orElseThrow().moves()).extracting(GameMove::ply).containsExactly(1);
        assertThat(gameRepository.findById(second.id()).orElseThrow().moves()).extracting(GameMove::ply).containsExactly(1);
    }

    @Test
    void findsNoGameForAnUnknownId() {
        assertThat(gameRepository.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    void rejectsSavingAGameThatChangedInTheMeantime() {
        UUID id = gameRepository.saveAndFlush(Game.start(owner)).id();
        entityManager.clear();
        Game stale = gameRepository.findById(id).orElseThrow();
        entityManager.detach(stale);

        // Another request saves the game in the meantime, which increases its version.
        execute("update games set version = version + 1 where id = ?1", id);

        // The stale copy still has the old version, so saving it must fail instead of overwriting that change.
        assertThatThrownBy(() -> gameRepository.saveAndFlush(stale))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void rejectsAMoveThatAnotherRequestStoredFirst() {
        Game game = gameRepository.saveAndFlush(Game.start(owner));
        assertThat(game.moves()).isEmpty();

        // Another request stores its first move before this one: the same race as two tabs playing at once.
        execute("insert into moves (game_id, ply, move, played_at) values (?1, 1, 'd2d4', now())", game.id());

        game.play(Move.of("e2e4"), owner.id(), NOW);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, exception ->
                        assertThat(GameExceptionHandler.violates(exception, GameExceptionHandler.ONE_MOVE_PER_PLY))
                                .as("recognized as a race by the exception handler")
                                .isTrue());
    }

    @Test
    void rejectsAMoveInAGameThatAnotherRequestLeftFirst() {
        Game game = gameRepository.saveAndFlush(Game.start(owner));
        assertThat(game.moves()).isEmpty();

        // Another request leaves the game first. Leaving adds no move, so only the version check can see it.
        execute("update games set status = 'LEFT', version = version + 1 where id = ?1", game.id());

        game.play(Move.of("e2e4"), owner.id(), NOW);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void raisesTheVersionWhenAPlayerJoins() {
        Game game = waitingFriendGame();
        long before = game.version();

        game.join(black);

        assertThat(gameRepository.saveAndFlush(game).version())
                .as("raised at the flush, so the join's answer can carry it (ADR 0016)")
                .isGreaterThan(before);
    }

    @Test
    void rejectsAJoinInAGameThatAnotherRequestLeftFirst() {
        Game game = waitingFriendGame();

        // Another request leaves the game first. Joining only adds a player row, so only the version check can see it.
        execute("update games set status = 'LEFT', version = version + 1 where id = ?1", game.id());

        game.join(black);
        assertThatThrownBy(() -> gameRepository.saveAndFlush(game))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    private Game waitingFriendGame() {
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);
        return gameRepository.saveAndFlush(game);
    }

    // The rules below can't be broken through Game, so these tests write SQL directly to check that the database
    // enforces them as well.

    @Test
    void rejectsASecondMoveWithTheSamePly() {
        Game game = Game.start(owner);
        game.addMove(Move.of("e2e4"));
        gameRepository.saveAndFlush(game);

        assertThatThrownBy(() -> execute(
                "insert into moves (game_id, ply, move, played_at) values (?1, 1, 'd2d4', now())", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("moves_one_per_ply");
    }

    @Test
    void rejectsAMoveWithoutAPositivePly() {
        Game game = gameRepository.saveAndFlush(Game.start(owner));

        assertThatThrownBy(() -> execute(
                "insert into moves (game_id, ply, move, played_at) values (?1, 0, 'e2e4', now())", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("moves_ply_positive");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "DRAW,        none,  games_status_known",
            "CHECKMATE,   GREEN, games_winner_known",
            "CHECKMATE,   none,  games_winner_when_won",
            "RESIGNED,    none,  games_winner_when_won",
            "IN_PROGRESS, WHITE, games_winner_when_won",
            "STALEMATE,   BLACK, games_winner_when_won",
            "LEFT,        WHITE, games_winner_when_won",
            "DRAW_AGREED, BLACK, games_winner_when_won",
            "TIMEOUT,     none,  games_winner_when_won",
    })
    void rejectsAnInvalidStatusAndWinner(String status, String winner, String constraint) {
        Game game = gameRepository.saveAndFlush(Game.start(owner));

        assertThatThrownBy(() -> execute(
                "update games set status = ?2, winner = ?3 where id = ?1", game.id(), status, winner))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining(constraint);
    }

    @Test
    void loadsAnOpenDrawOffer() {
        Game game = TestGames.friendGame(white, black);
        game.offerDraw(white.id());
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();

        assertThat(loaded.drawOfferedBy()).contains(Color.WHITE);
    }

    @Test
    void rejectsAnUnknownDrawOfferColor() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));

        assertThatThrownBy(() -> execute("update games set draw_offered_by = 'GREEN' where id = ?1", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("games_draw_offer_known");
    }

    @Test
    void rejectsADrawOfferInAGameThatHasEnded() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));

        assertThatThrownBy(() -> execute(
                "update games set status = 'LEFT', draw_offered_by = 'WHITE' where id = ?1", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("games_draw_offer_only_in_progress");
    }

    @Test
    void rejectsAnUnknownMode() {
        Game game = gameRepository.saveAndFlush(Game.start(owner));

        assertThatThrownBy(() -> execute("update games set mode = 'BOT' where id = ?1", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("games_mode_known");
    }

    @Test
    void rejectsAGameWithoutAMode() {
        // The migration's default is only for the games stored before it, so a new game must set its mode.
        assertThatThrownBy(() -> execute(
                "insert into games (id, status, fen, version, created_at, updated_at) "
                        + "values (?1, 'IN_PROGRESS', ?2, 0, now(), now())",
                UUID.randomUUID(), Fen.STARTING_POSITION))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("\"mode\"");
    }

    @Test
    void rejectsAPlayerWithAnUnknownColor() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));

        assertThatThrownBy(() -> execute("insert into players (game_id, user_id, color, joined_at) "
                + "values (?1, ?2, 'GREEN', now())", game.id(), white.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("players_color_known");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "CHECKMATE,   WHITE",
            "CHECKMATE,   BLACK",
            "STALEMATE,   none",
            "LEFT,        none",
            "RESIGNED,    WHITE",
            "DRAW_AGREED, none",
            "TIMEOUT,     BLACK",
    })
    void acceptsAValidStatusAndWinner(String status, String winner) {
        Game game = gameRepository.saveAndFlush(Game.start(owner));

        execute("update games set status = ?2, winner = ?3 where id = ?1", game.id(), status, winner);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();
        assertThat(loaded.status()).isEqualTo(GameStatus.valueOf(status));
        assertThat(loaded.winner().map(Enum::name)).isEqualTo(Optional.ofNullable(winner));
    }

    @Test
    void loadsATimedFriendGameWithFullStoppedClocks() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black, new TimeControl(3, 2)));
        entityManager.clear();

        GameClock clock = gameRepository.findById(game.id()).orElseThrow().clock().orElseThrow();

        assertThat(clock.timeControl()).isEqualTo(new TimeControl(3, 2));
        assertThat(clock.timeLeftMs(Color.WHITE, Color.WHITE, NOW)).isEqualTo(180_000);
        assertThat(clock.timeLeftMs(Color.BLACK, Color.WHITE, NOW)).isEqualTo(180_000);
        assertThat(clock.running(Color.WHITE)).isEmpty();
    }

    @Test
    void loadsARunningClockWithItsDeadline() {
        Game game = TestGames.friendGame(white, black, new TimeControl(3, 2));
        game.play(Move.of("e2e4"), white.id(), NOW);
        game.play(Move.of("e7e5"), black.id(), NOW.plusSeconds(7));
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        GameClock clock = gameRepository.findById(game.id()).orElseThrow().clock().orElseThrow();

        // Black thought 7 s and got 2 s back; White's clock runs from the moment of Black's move.
        Instant blackMoved = NOW.plusSeconds(7);
        assertThat(clock.timeLeftMs(Color.BLACK, Color.WHITE, blackMoved)).isEqualTo(175_000);
        assertThat(clock.timeLeftMs(Color.WHITE, Color.WHITE, blackMoved)).isEqualTo(180_000);
        assertThat(clock.running(Color.WHITE)).contains(Color.WHITE);
        assertThat(clock.deadline()).contains(blackMoved.plusSeconds(180));
    }

    @Test
    void loadsAGameWithoutATimeLimitWithoutClocks() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));
        entityManager.clear();

        assertThat(gameRepository.findById(game.id()).orElseThrow().clock()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "increment_seconds = null                                         | games_clock_complete",
            "black_time_left_ms = null                                        | games_clock_complete",
            "initial_seconds = 0                                              | games_clock_not_negative",
            "white_time_left_ms = -1                                          | games_clock_not_negative",
            "mode = 'SOLO'                                                    | games_clock_only_friend",
            "turn_started_at = now()                                          | games_clock_running_complete",
            "clock_deadline = now()                                           | games_clock_running_complete",
            "turn_started_at = now(), clock_deadline = now(), status = 'LEFT' | games_clock_running_only_in_progress",
    })
    void rejectsInconsistentClocks(String change, String constraint) {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black, new TimeControl(3, 2)));

        assertThatThrownBy(() -> execute("update games set " + change + " where id = ?1", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining(constraint);
    }

    @Test
    void rejectsARunningClockInAGameWithoutATimeLimit() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black));

        assertThatThrownBy(() -> execute(
                "update games set turn_started_at = now(), clock_deadline = now() where id = ?1", game.id()))
                .isInstanceOf(PersistenceException.class)
                .rootCause().hasMessageContaining("games_clock_running_only_in_progress");
    }

    @Test
    void acceptsARunningClockInATimedGameInProgress() {
        Game game = gameRepository.saveAndFlush(TestGames.friendGameWithoutPlayers(black, new TimeControl(3, 2)));

        execute("update games set turn_started_at = now(), clock_deadline = now() + interval '3 minutes' "
                + "where id = ?1", game.id());
    }

    @Test
    void findsTheGamesWhoseRunningClockHasReachedZero() {
        Instant now = Instant.parse("2026-12-01T12:00:00Z");
        Game dueNow = runningTimedGame(now.minusSeconds(180));
        Game overdue = runningTimedGame(now.minusSeconds(200));
        Game notYetDue = runningTimedGame(now.minusSeconds(179));
        Game ended = runningTimedGame(now.minusSeconds(200));
        ended.endOnTime(now.minusSeconds(10));
        gameRepository.saveAllAndFlush(List.of(dueNow, overdue, notYetDue, ended));

        // Other tests' committed games may be due too, so this only looks at its own.
        assertThat(gameRepository.findIdsOutOfTime(now))
                .contains(dueNow.id(), overdue.id())
                .doesNotContain(notYetDue.id(), ended.id());
    }

    /**
     * Returns a 3+2 friend game in which White played 1. e4 at this moment, so Black's clock runs out 180 s later.
     */
    private Game runningTimedGame(Instant whiteMoved) {
        Game game = TestGames.friendGame(white, black, new TimeControl(3, 2));
        game.play(Move.of("e2e4"), white.id(), whiteMoved);
        return game;
    }

    @Test
    void summarizesTheGamesOfAUserWithTheirOpponent() {
        Game timed = TestGames.friendGame(white, black, new TimeControl(3, 2));
        Game waiting = TestGames.waitingFriendGame(white, Color.BLACK, black);
        Game othersSoloGame = Game.start(owner);
        gameRepository.saveAllAndFlush(List.of(timed, waiting, othersSoloGame));
        updatedAt(timed, NOW.minusSeconds(60));
        updatedAt(waiting, NOW);

        assertThat(summaries(white))
                .containsExactly(
                        new GameSummary(waiting.id(), GameMode.FRIEND, null, Color.BLACK, null, GameStatus.IN_PROGRESS,
                                null, NOW),
                        new GameSummary(timed.id(), GameMode.FRIEND, "black", Color.WHITE, new TimeControl(3, 2),
                                GameStatus.IN_PROGRESS, null, NOW.minusSeconds(60)));
    }

    @Test
    void summarizesASoloGameWithoutOpponentAndColor() {
        Game game = Game.start(owner);
        game.addMove(Move.of("e2e4"));
        gameRepository.saveAndFlush(game);
        updatedAt(game, NOW);

        assertThat(summaries(owner)).containsExactly(
                new GameSummary(game.id(), GameMode.SOLO, null, null, null, GameStatus.IN_PROGRESS, null, NOW));
    }

    @Test
    void summarizesAnEndedGameWithItsWinner() {
        Game game = TestGames.friendGame(white, black);
        game.resign(black.id(), NOW);
        gameRepository.saveAndFlush(game);

        assertThat(summaries(black))
                .extracting(GameSummary::opponent, GameSummary::yourColor, GameSummary::status, GameSummary::winner)
                .containsExactly(tuple("white", Color.BLACK, GameStatus.RESIGNED, Color.WHITE));
    }

    @Test
    void listsTheGamesInProgressFirstThenTheOneThatChangedLastFirst() {
        Game endedLast = Game.start(owner);
        endedLast.leave(owner.id());
        Game endedFirst = Game.start(owner);
        endedFirst.leave(owner.id());
        Game changedLast = Game.start(owner);
        Game changedFirst = Game.start(owner);
        gameRepository.saveAllAndFlush(List.of(endedLast, endedFirst, changedLast, changedFirst));
        updatedAt(endedLast, NOW.plusSeconds(60));
        updatedAt(endedFirst, NOW.minusSeconds(120));
        updatedAt(changedLast, NOW);
        updatedAt(changedFirst, NOW.minusSeconds(60));

        assertThat(summaries(owner))
                .extracting(GameSummary::id)
                .containsExactly(changedLast.id(), changedFirst.id(), endedLast.id(), endedFirst.id());
    }

    @Test
    void splitsTheGamesIntoPages() {
        List<Game> games = List.of(Game.start(owner), Game.start(owner), Game.start(owner));
        gameRepository.saveAllAndFlush(games);
        for (int i = 0; i < games.size(); i++) {
            updatedAt(games.get(i), NOW.minusSeconds(i));
        }

        Slice<GameSummary> first = gameRepository.findSummaries(owner.id(), PageRequest.of(0, 2));
        Slice<GameSummary> second = gameRepository.findSummaries(owner.id(), PageRequest.of(1, 2));

        assertThat(first.getContent()).extracting(GameSummary::id).containsExactly(games.get(0).id(), games.get(1).id());
        assertThat(first.hasNext()).isTrue();
        assertThat(second.getContent()).extracting(GameSummary::id).containsExactly(games.get(2).id());
        assertThat(second.hasNext()).isFalse();
    }

    @Test
    void listsTheOpponentWhoseLastGameChangedLastFirst() {
        User anna = entityManager.persist(user("anna"));
        Game withBlack = TestGames.friendGame(white, black);
        Game withAnna = TestGames.friendGame(anna, white);
        gameRepository.saveAllAndFlush(List.of(withBlack, withAnna));
        updatedAt(withBlack, NOW);
        updatedAt(withAnna, NOW.minusSeconds(60));

        assertThat(recentOpponents(white)).containsExactly("black", "anna");
    }

    @Test
    void listsEachOpponentOnceByTheirLastGame() {
        User anna = entityManager.persist(user("anna"));
        Game oldWithBlack = TestGames.friendGame(white, black);
        Game withAnna = TestGames.friendGame(white, anna);
        Game newWithBlack = TestGames.friendGame(black, white);
        gameRepository.saveAllAndFlush(List.of(oldWithBlack, withAnna, newWithBlack));
        updatedAt(oldWithBlack, NOW.minusSeconds(120));
        updatedAt(withAnna, NOW.minusSeconds(60));
        updatedAt(newWithBlack, NOW);

        assertThat(recentOpponents(white)).containsExactly("black", "anna");
    }

    @Test
    void listsNoOpponentFromSoloOrWaitingGames() {
        gameRepository.saveAllAndFlush(List.of(Game.start(white),
                TestGames.waitingFriendGame(white, Color.WHITE, black)));

        assertThat(recentOpponents(white)).isEmpty();
    }

    @Test
    void listsOnlyTheUsersOwnOpponents() {
        User anna = entityManager.persist(user("anna"));
        gameRepository.saveAllAndFlush(List.of(TestGames.friendGame(white, black),
                TestGames.friendGame(anna, owner)));

        assertThat(recentOpponents(white)).containsExactly("black");
        assertThat(recentOpponents(owner)).containsExactly("anna");
    }

    @Test
    void listsOpponentsUpToTheLimit() {
        List<Game> games = IntStream.range(0, 3)
                .mapToObj(i -> TestGames.friendGame(white, entityManager.persist(user("opponent" + i))))
                .toList();
        gameRepository.saveAllAndFlush(games);
        for (int i = 0; i < games.size(); i++) {
            updatedAt(games.get(i), NOW.minusSeconds(i));
        }

        assertThat(gameRepository.findRecentOpponents(white.id(), Limit.of(2)))
                .containsExactly("opponent0", "opponent1");
    }

    @Test
    void listsTheGamesTheUserIsInvitedToNewestFirst() {
        User anna = entityManager.persist(user("anna"));
        Game fromWhite = TestGames.invitingFriendGame(white, Color.WHITE, black);
        Game fromAnna = TestGames.invitingFriendGame(anna, Color.BLACK, black);
        gameRepository.saveAllAndFlush(List.of(fromWhite, fromAnna));
        createdAt(fromWhite, NOW.minusSeconds(60));
        createdAt(fromAnna, NOW);

        assertThat(invites(black))
                .extracting(Invite::gameId, Invite::invitedBy, Invite::timeControl, Invite::invitedAt)
                .containsExactly(tuple(fromAnna.id(), "anna", null, NOW),
                        tuple(fromWhite.id(), "white", null, NOW.minusSeconds(60)));
    }

    @Test
    void loadsADeclinedInvite() {
        Game game = TestGames.invitingFriendGame(white, Color.WHITE, black);
        game.decline(black.id());
        gameRepository.saveAndFlush(game);
        entityManager.clear();

        Game loaded = gameRepository.findById(game.id()).orElseThrow();
        assertThat(loaded.status()).isEqualTo(GameStatus.DECLINED);
        assertThat(loaded.winner()).isEmpty();
        assertThat(invites(black)).isEmpty();
    }

    @Test
    void listsTheTimeControlOfAnInvite() {
        gameRepository.saveAndFlush(TestGames.invitingFriendGame(white, Color.WHITE, black, new TimeControl(3, 2)));

        assertThat(invites(black)).extracting(Invite::timeControl).containsExactly(new TimeControl(3, 2));
    }

    @Test
    void listsNoInviteThatWasJoinedOrLeft() {
        Game joined = TestGames.invitingFriendGame(white, Color.WHITE, black);
        joined.join(black);
        Game left = TestGames.invitingFriendGame(white, Color.WHITE, black);
        left.leave(white.id());
        gameRepository.saveAllAndFlush(List.of(joined, left));

        assertThat(invites(black)).isEmpty();
    }

    @Test
    void listsOnlyTheUsersOwnInvites() {
        gameRepository.saveAllAndFlush(List.of(TestGames.invitingFriendGame(white, Color.WHITE, black),
                TestGames.waitingFriendGame(white, Color.WHITE, owner)));

        assertThat(invites(white)).as("the creator isn't invited to their own game").isEmpty();
        assertThat(invites(owner)).as("a game anyone may join invites no one").isEmpty();
        assertThat(invites(black)).hasSize(1);
    }

    @Test
    void listsInvitesUpToTheLimit() {
        List<Game> games = IntStream.range(0, 3)
                .mapToObj(i -> TestGames.invitingFriendGame(white, Color.WHITE, black))
                .toList();
        gameRepository.saveAllAndFlush(games);
        for (int i = 0; i < games.size(); i++) {
            createdAt(games.get(i), NOW.minusSeconds(i));
        }

        assertThat(gameRepository.findInvites(black.id(), Limit.of(2)))
                .extracting(Invite::gameId)
                .containsExactly(games.get(0).id(), games.get(1).id());
    }

    private List<Invite> invites(User user) {
        return gameRepository.findInvites(user.id(), Limit.of(GameService.MAX_INVITES));
    }

    /**
     * Sets when the game was started, which Hibernate otherwise sets from the computer's clock when it saves the game.
     */
    private void createdAt(Game game, Instant createdAt) {
        execute("update games set created_at = ?1 where id = ?2", createdAt, game.id());
    }

    private List<String> recentOpponents(User user) {
        return gameRepository.findRecentOpponents(user.id(), Limit.of(GameService.MAX_RECENT_OPPONENTS));
    }

    private List<GameSummary> summaries(User user) {
        return gameRepository.findSummaries(user.id(), PageRequest.of(0, 20)).getContent();
    }

    /**
     * Sets when the game last changed, which Hibernate otherwise sets from the computer's clock when it saves the game.
     */
    private void updatedAt(Game game, Instant updatedAt) {
        execute("update games set updated_at = ?1 where id = ?2", updatedAt, game.id());
    }

    private void execute(String sql, Object... parameters) {
        var query = entityManager.getEntityManager().createNativeQuery(sql);
        for (int i = 0; i < parameters.length; i++) {
            query.setParameter(i + 1, parameters[i]);
        }
        query.executeUpdate();
    }
}
