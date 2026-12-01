package org.srt.chess.user;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The logged-in user, as Spring Security keeps it in the session (ADR 0019). Controllers get it with
 * {@code @AuthenticationPrincipal}.
 * <p>
 * It holds the password hash only while the login checks the password; Spring Security then calls
 * {@link #eraseCredentials()}, so the session never holds the hash. Sessions are serialized when they are stored in
 * the database (#200), hence {@code Serializable} through {@link UserDetails}. There are no roles yet, so it grants no
 * authorities.
 * <p>
 * The {@code serialVersionUID} is fixed, so a session stored before a deploy can still be read after it. Without it,
 * Java derives one from the class's shape, and adding a field or method would make every stored session unreadable.
 * Raise it only for a change that old sessions really can't be read with.
 */
public final class AuthenticatedUser implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String username;
    private String passwordHash;

    private AuthenticatedUser(UUID id, String username, String passwordHash) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
    }

    /**
     * For checking a login: with the password hash.
     */
    static AuthenticatedUser forLogin(User user) {
        return new AuthenticatedUser(user.id(), user.username(), user.passwordHash());
    }

    /**
     * For a user whose password was just checked, or just chosen at sign-up: without the hash.
     */
    static AuthenticatedUser of(UserResponse user) {
        return new AuthenticatedUser(user.id(), user.username(), null);
    }

    public UUID id() {
        return id;
    }

    /**
     * The username as typed at sign-up.
     */
    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }

    UserResponse toResponse() {
        return new UserResponse(id, username);
    }

    /**
     * Two logins of the same account are equal, which Spring Security relies on, for example to count the sessions of
     * a user.
     */
    @Override
    public boolean equals(Object other) {
        return other instanceof AuthenticatedUser user && id.equals(user.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "AuthenticatedUser[id=" + id + ", username=" + username + "]";
    }
}
