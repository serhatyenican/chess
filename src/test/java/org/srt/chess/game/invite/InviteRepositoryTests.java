package org.srt.chess.game.invite;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.srt.chess.TestcontainersConfiguration;
import org.srt.chess.engine.Color;
import org.srt.chess.game.Game;
import org.srt.chess.game.GameRepository;
import org.srt.chess.game.GameStatus;
import org.srt.chess.game.TestGames;
import org.srt.chess.game.clock.TimeControl;
import org.srt.chess.user.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.srt.chess.user.TestUsers.user;

/**
 * Reads invites and recent opponents with {@link InviteRepository} against a Testcontainers Postgres with the Flyway
 * schema, as {@code GameRepositoryTests} does for the games: {@code @DataJpaTest} starts only JPA, Flyway and the
 * database, and rolls back each test's transaction at the end. The games are stored with {@link GameRepository}.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class InviteRepositoryTests {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    GameRepository gameRepository;

    @Autowired
    InviteRepository inviteRepository;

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

        assertThat(inviteRepository.findRecentOpponents(white.id(), Limit.of(2)))
                .containsExactly("opponent0", "opponent1");
    }

    @Test
    void listsTheGamesTheUserIsInvitedToNewestFirst() {
        User anna = entityManager.persist(user("anna"));
        Game fromWhite = TestGames.waitingFriendGame(white, Color.WHITE, black);
        Game fromAnna = TestGames.waitingFriendGame(anna, Color.BLACK, black);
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
        Game game = TestGames.waitingFriendGame(white, Color.WHITE, black);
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
        gameRepository.saveAndFlush(TestGames.waitingFriendGame(white, Color.WHITE, black, new TimeControl(3, 2)));

        assertThat(invites(black)).extracting(Invite::timeControl).containsExactly(new TimeControl(3, 2));
    }

    @Test
    void listsNoInviteThatWasJoinedOrLeft() {
        Game joined = TestGames.waitingFriendGame(white, Color.WHITE, black);
        joined.join(black);
        Game left = TestGames.waitingFriendGame(white, Color.WHITE, black);
        left.leave(white.id());
        gameRepository.saveAllAndFlush(List.of(joined, left));

        assertThat(invites(black)).isEmpty();
    }

    @Test
    void listsOnlyTheUsersOwnInvites() {
        gameRepository.saveAllAndFlush(List.of(TestGames.waitingFriendGame(white, Color.WHITE, black),
                Game.start(owner)));

        assertThat(invites(white)).as("the creator isn't invited to their own game").isEmpty();
        assertThat(invites(owner)).as("a solo game invites no one").isEmpty();
        assertThat(invites(black)).hasSize(1);
    }

    @Test
    void listsInvitesUpToTheLimit() {
        List<Game> games = IntStream.range(0, 3)
                .mapToObj(i -> TestGames.waitingFriendGame(white, Color.WHITE, black))
                .toList();
        gameRepository.saveAllAndFlush(games);
        for (int i = 0; i < games.size(); i++) {
            createdAt(games.get(i), NOW.minusSeconds(i));
        }

        assertThat(inviteRepository.findInvites(black.id(), Limit.of(2)))
                .extracting(Invite::gameId)
                .containsExactly(games.get(0).id(), games.get(1).id());
    }

    private List<Invite> invites(User user) {
        return inviteRepository.findInvites(user.id(), Limit.of(InviteService.MAX_INVITES));
    }

    /**
     * Sets when the game was started, which Hibernate otherwise sets from the computer's clock when it saves the game.
     */
    private void createdAt(Game game, Instant createdAt) {
        execute("update games set created_at = ?1 where id = ?2", createdAt, game.id());
    }

    private List<String> recentOpponents(User user) {
        return inviteRepository.findRecentOpponents(user.id(), Limit.of(InviteService.MAX_RECENT_OPPONENTS));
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
