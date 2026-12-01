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

    @CreationTimestamp
    private Instant joinedAt;

    protected Player() {
        // for JPA
    }

    Player(Game game, User user, Color color) {
        this.game = game;
        this.user = user;
        this.color = color;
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


    public Instant joinedAt() {
        return joinedAt;
    }
}
