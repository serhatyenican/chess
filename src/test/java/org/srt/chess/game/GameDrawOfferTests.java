package org.srt.chess.game;

import org.junit.jupiter.api.Test;
import org.srt.chess.engine.Color;
import org.srt.chess.engine.Move;
import org.srt.chess.user.User;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.srt.chess.user.TestUsers.user;

/**
 * Offering, withdrawing, declining and accepting a draw, and how moves and endings answer an open offer (ADR 0017).
 * Without a database.
 */
class GameDrawOfferTests {

    private final User owner = user("owner");

    private final User whiteUser = user("white");

    private final User blackUser = user("black");

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");

    private final PlayerToken white = PlayerToken.generate();
    private final PlayerToken black = PlayerToken.generate();
    private final PlayerToken stranger = PlayerToken.generate();

    private final Game game = friendGameWithBothPlayers();

    @Test
    void letsAPlayerOfferADraw() {
        game.offerDraw(Optional.of(black));

        assertThat(game.drawOfferedBy()).contains(Color.BLACK);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsOfferingTwice() {
        game.offerDraw(Optional.of(white));

        assertThatThrownBy(() -> game.offerDraw(Optional.of(white)))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " already has your draw offer");
    }

    @Test
    void tellsAPlayerWhoOffersBackToAcceptInstead() {
        game.offerDraw(Optional.of(white));

        assertThatThrownBy(() -> game.offerDraw(Optional.of(black)))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " already has a draw offer from your opponent: accept it with "
                        + "{\"status\": \"DRAW_AGREED\"}");
        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
    }

    @Test
    void rejectsAnOfferWithoutAPlayersToken() {
        assertThatThrownBy(() -> game.offerDraw(Optional.empty())).isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.offerDraw(Optional.of(stranger))).isInstanceOf(NotAPlayerException.class);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAnOfferWhileWaitingForTheOpponent() {
        Game waiting = Game.startFriendGame();
        waiting.addPlayer(whiteUser, Color.WHITE, white.hash());

        assertThatThrownBy(() -> waiting.offerDraw(Optional.of(white))).isInstanceOf(WaitingForOpponentException.class);
        assertThat(waiting.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAnOfferInAGameThatHasEnded() {
        game.resign(Optional.of(white), NOW);

        assertThatThrownBy(() -> game.offerDraw(Optional.of(black))).isInstanceOf(GameOverException.class);
    }

    @Test
    void rejectsAnOfferInASoloGameWhateverTheToken() {
        Game solo = Game.start(owner);

        assertThatThrownBy(() -> solo.offerDraw(Optional.empty()))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + solo.id() + " is a solo game, which has no draw offers");
    }

    @Test
    void letsTheOffererWithdrawTheOffer() {
        game.offerDraw(Optional.of(white));

        game.cancelDrawOffer(Optional.of(white));

        assertThat(game.drawOfferedBy()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void letsTheOtherPlayerDeclineTheOffer() {
        game.offerDraw(Optional.of(white));

        game.cancelDrawOffer(Optional.of(black));

        assertThat(game.drawOfferedBy()).isEmpty();
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsRemovingAnOfferThatIsNotThere() {
        assertThatThrownBy(() -> game.cancelDrawOffer(Optional.of(black)))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has no open draw offer");
    }

    @Test
    void rejectsRemovingAnOfferWithoutAPlayersToken() {
        game.offerDraw(Optional.of(white));

        assertThatThrownBy(() -> game.cancelDrawOffer(Optional.empty())).isInstanceOf(NotAPlayerException.class);
        assertThatThrownBy(() -> game.cancelDrawOffer(Optional.of(stranger)))
                .isInstanceOf(NotAPlayerException.class);
        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
    }

    @Test
    void letsTheOtherPlayerAcceptTheOffer() {
        game.offerDraw(Optional.of(white));

        game.acceptDraw(Optional.of(black), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.DRAW_AGREED);
        assertThat(game.winner()).isEmpty();
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsAcceptingTheCallersOwnOffer() {
        game.offerDraw(Optional.of(white));

        assertThatThrownBy(() -> game.acceptDraw(Optional.of(white), NOW))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has only your own draw offer, which your opponent must accept");
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingWithoutAnOffer() {
        assertThatThrownBy(() -> game.acceptDraw(Optional.of(black), NOW))
                .isInstanceOf(DrawOfferException.class)
                .hasMessage("Game " + game.id() + " has no open draw offer");
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingWithoutAPlayersToken() {
        game.offerDraw(Optional.of(white));

        assertThatThrownBy(() -> game.acceptDraw(Optional.empty(), NOW)).isInstanceOf(NotAPlayerException.class);
        assertThat(game.status()).isEqualTo(GameStatus.IN_PROGRESS);
    }

    @Test
    void rejectsAcceptingInASoloGame() {
        Game solo = Game.start(owner);

        assertThatThrownBy(() -> solo.acceptDraw(Optional.empty(), NOW))
                .isInstanceOf(StatusChangeNotAllowedException.class)
                .hasMessage("Only a player of a friend game can agree to a draw: a solo game has no opponent");
    }

    @Test
    void clearsTheOfferWhenThePlayerItWasMadeToMoves() {
        game.offerDraw(Optional.of(black));

        game.play(Move.of("e2e4"), Optional.of(white), NOW);

        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void keepsTheOfferWhenTheOffererMoves() {
        game.offerDraw(Optional.of(white));

        game.play(Move.of("e2e4"), Optional.of(white), NOW);

        assertThat(game.drawOfferedBy()).contains(Color.WHITE);
        game.play(Move.of("e7e5"), Optional.of(black), NOW);
        assertThat(game.drawOfferedBy()).as("Black answered by moving").isEmpty();
    }

    @Test
    void clearsTheOfferWhenTheOfferersMoveEndsTheGame() {
        // Fool's mate: Black offers a draw, then mates. A game that has ended never shows an offer.
        game.play(Move.of("f2f3"), Optional.of(white), NOW);
        game.play(Move.of("e7e5"), Optional.of(black), NOW);
        game.play(Move.of("g2g4"), Optional.of(white), NOW);
        game.offerDraw(Optional.of(black));

        game.play(Move.of("d8h4"), Optional.of(black), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.CHECKMATE);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void clearsTheOfferWhenAPlayerResigns() {
        game.offerDraw(Optional.of(white));

        game.resign(Optional.of(black), NOW);

        assertThat(game.status()).isEqualTo(GameStatus.RESIGNED);
        assertThat(game.drawOfferedBy()).isEmpty();
    }

    @Test
    void rejectsRemovingAnOfferInAGameThatHasEnded() {
        game.offerDraw(Optional.of(white));
        game.acceptDraw(Optional.of(black), NOW);

        assertThatThrownBy(() -> game.cancelDrawOffer(Optional.of(white))).isInstanceOf(GameOverException.class);
        assertThatThrownBy(() -> game.acceptDraw(Optional.of(black), NOW)).isInstanceOf(GameOverException.class);
    }

    private Game friendGameWithBothPlayers() {
        Game friendGame = Game.startFriendGame();
        friendGame.addPlayer(whiteUser, Color.WHITE, white.hash());
        friendGame.join(blackUser, black.hash());
        return friendGame;
    }
}
