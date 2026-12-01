package org.srt.chess.game;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.srt.chess.engine.Color;
import org.srt.chess.user.User;

import java.time.Instant;

/**
 * A player of a game: the account that plays it and its color (ADR 0020). A friend game has up to two, one per
 * color; a solo game has one, its owner, with no color, who plays both sides.
 * <p>
 * Until the server decides by login (#205), a friend game's player also holds the SHA-256 hash of their secret token
 * (ADR 0015). The token itself is never stored, so a leaked database hands out no tokens. The solo owner has none.
 */
@Entity
@Table(name = "players")
public class Player {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "game_id")
    private Game game;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    // Null for the owner of a solo game.
    @Enumerated(EnumType.STRING)
    private Color color;

    // Null for the owner of a solo game.

    private String tokenHash;

    @CreationTimestamp
    private Instant joinedAt;

    protected Player() {
        // for JPA
    }

    Player(Game game, User user, Color color, String tokenHash) {
        this.game = game;
        this.user = user;
        this.color = color;
        this.tokenHash = tokenHash;
    }

    public User user() {
        return user;
    }

    /**
     * Returns the color this player plays, or {@code null} for the owner of a solo game.
     */
    public Color color() {
        return color;
    }

    /**
     * Returns whether this player plays the given color: the owner of a solo game plays both.
     */
    boolean plays(Color side) {
        return color == null || color == side;
    }

    public String tokenHash() {
        return tokenHash;
    }

    public Instant joinedAt() {
        return joinedAt;
    }
}
