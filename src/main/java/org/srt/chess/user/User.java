package org.srt.chess.user;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.UUID;

/**
 * A user account (ADR 0019): a username, shown to others as typed, and the bcrypt hash of the password. The password
 * itself is never stored.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    private String username;

    private String passwordHash;

    @CreationTimestamp
    private Instant createdAt;

    protected User() {
        // for JPA
    }

    User(String username, String passwordHash) {
        this.id = UUID.randomUUID();
        this.username = username;
        this.passwordHash = passwordHash;
    }

    public UUID id() {
        return id;
    }

    public String username() {
        return username;
    }

    String passwordHash() {
        return passwordHash;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
