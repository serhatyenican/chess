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

import java.time.Instant;

/**
 * One of the two players of a friend game: the color they play and the SHA-256 hash of their secret token
 * (ADR 0015). The token itself is never stored, so a leaked database hands out no tokens.
 * <p>
 * A player is a row of its own, not a column on the game, so that a user account can point to it later.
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

    @Enumerated(EnumType.STRING)
    private Color color;

    private String tokenHash;

    @CreationTimestamp
    private Instant joinedAt;

    protected Player() {
        // for JPA
    }

    Player(Game game, Color color, String tokenHash) {
        this.game = game;
        this.color = color;
        this.tokenHash = tokenHash;
    }

    public Color color() {
        return color;
    }

    public String tokenHash() {
        return tokenHash;
    }

    public Instant joinedAt() {
        return joinedAt;
    }
}
