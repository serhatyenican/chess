package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.srt.chess.game.exception.DrawOfferException;
import org.srt.chess.game.exception.GameOverException;
import org.srt.chess.game.exception.NotAPlayerException;
import org.srt.chess.game.exception.StatusChangeNotAllowedException;
import org.srt.chess.game.exception.WaitingForOpponentException;
import org.srt.chess.user.User;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * Offering, withdrawing, declining and accepting a draw, and how moves and endings answer an open offer (ADR 0017).
 * Without a database.
 */
class GameDrawOfferTests {

    private final User owner = user("owner");

    private final User white = user("white");

    private final User black = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final User stranger = user("stranger");

    private final Game game = friendGameWithBothPlayers();

    @Test
    void letsAPlayerOfferADraw() {
        game.offerDraw(black.id());

        assertThat(game.drawOfferedBy()).contains(Color.BLACK);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsOfferingTwice() {
        game.offerDraw(white.id());

        assertThatThrownBy(() -> game.offerDraw(white.id()))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " already has your draw offer");
    }

    @Test
    void tellsAPlayerWhoOffersBackToAcceptInstead() {
        game.offerDraw(white.id());

        assertThatThrownBy(() -> game.offerDraw(black.id()))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " already has a draw offer from your opponent: accept it with "
                        + "{\"status\": \"DRAW_AGREED\"}");
        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
    }

    @Test
    void rejectsAnOfferBySomeoneWhoIsNotOneOfThePlayers() {
        assertThatThrownBy(() -> game.offerDraw(stranger.id())).isInstanceOf(NotAPlayerException.class);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAnOfferWhileWaitingForTheOpponent() {
        Game waiting = TestGames.waitingFriendGame(white, Color.WHITE, black);

        assertThatThrownBy(() -> waiting.offerDraw(white.id())).isInstanceOf(WaitingForOpponentException.class);
        assertThat(waiting.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAnOfferInAGameThatHasEnded() {
        game.resign(white.id(), NOW);

        assertThatThrownBy(() -> game.offerDraw(black.id())).isInstanceOf(GameOverException.class);
    }

    @Test
    void rejectsAnOfferInASoloGameWhoeverAsks() {
        Game solo = Game.start(owner);

        assertThatThrownBy(() -> solo.offerDraw(owner.id()))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + solo.id() + " is a solo game, which has no draw offers");
    }

    @Test
    void letsTheOffererWithdrawTheOffer() {
        game.offerDraw(white.id());

        game.cancelDrawOffer(white.id());

        assertThat(game.drawOfferedBy()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void letsTheOtherPlayerDeclineTheOffer() {
        game.offerDraw(white.id());

        game.cancelDrawOffer(black.id());

        assertThat(game.drawOfferedBy()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsRemovingAnOfferThatIsNotThere() {
        assertThatThrownBy(() -> game.cancelDrawOffer(black.id()))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has no open draw offer");
    }

    @Test
    void rejectsRemovingAnOfferBySomeoneWhoIsNotOneOfThePlayers() {
        game.offerDraw(white.id());

        assertThatThrownBy(() -> game.cancelDrawOffer(stranger.id()))
                .isInstanceOf(NotAPlayerException.class);
        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
    }

    @Test
    void letsTheOtherPlayerAcceptTheOffer() {
        game.offerDraw(white.id());

        game.acceptDraw(black.id(), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.DRAW_AGREED);
        assertThat(game.winner()).isEmpty();
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAcceptingTheCallersOwnOffer() {
        game.offerDraw(white.id());

        assertThatThrownBy(() -> game.acceptDraw(white.id(), NOW))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has only your own draw offer, which your opponent must accept");
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingWithoutAnOffer() {
        assertThatThrownBy(() -> game.acceptDraw(black.id(), NOW))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has no open draw offer");
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingBySomeoneWhoIsNotOneOfThePlayers() {
        game.offerDraw(white.id());

        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingInASoloGame() {
        Game solo = Game.start(owner);

        assertThatThrownBy(() -> solo.acceptDraw(owner.id(), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Only a player of a friend game can agree to a draw: a solo game has no opponent");
    }

    @Test
    void clearsTheOfferWhenThePlayerItWasMadeToMoves() {
        game.offerDraw(black.id());

        game.play(Move.of("e2e4"), white.id(), NOW);

        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void keepsTheOfferWhenTheOffererMoves() {
        game.offerDraw(white.id());

        game.play(Move.of("e2e4"), white.id(), NOW);

        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
        game.play(Move.of("e7e5"), black.id(), NOW);
        assertThat(game.drawOfferedBy()).as("Black answered by moving").isEmpty();
    }

    @Test
    void clearsTheOfferWhenTheOfferersMoveEndsTheGame() {
        // Fool's mate: Black offers a draw, then mates. A game that has ended never shows an offer.
        game.play(Move.of("f2f3"), white.id(), NOW);
        game.play(Move.of("e7e5"), black.id(), NOW);
        game.play(Move.of("g2g4"), white.id(), NOW);
        game.offerDraw(black.id());

        game.play(Move.of("d8h4"), black.id(), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.CHECKMATE);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void clearsTheOfferWhenAPlayerResigns() {
        game.offerDraw(white.id());

        game.resign(black.id(), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsRemovingAnOfferInAGameThatHasEnded() {
        game.offerDraw(white.id());
        game.acceptDraw(black.id(), NOW);

        assertThatThrownBy(() -> game.cancelDrawOffer(white.id())).isInstanceOf(GameOverException.class);
        assertThatThrownBy(() -> game.acceptDraw(black.id(), NOW)).isInstanceOf(GameOverException.class);
    }

    private Game friendGameWithBothPlayers() {
        return TestGames.friendGame(white, black);
    }
}
