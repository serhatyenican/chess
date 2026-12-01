package org.srt.chess.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Logs a user in and out of the HTTP session, for our own JSON endpoints (ADR 0019).
 * <p>
 * Spring Security does these steps by itself only for its form login. On login: check the password, give the session
 * a new id and the browser a new CSRF token ({@link SessionAuthenticationStrategy}), and save the login in the session
 * ({@link SecurityContextRepository}); without that last step, the next request would be anonymous again. On logout:
 * end the session and give the browser a new CSRF token ({@link LogoutHandler}).
 */
@Component
class SessionLogin {

    private final SecurityContextHolderStrategy securityContextHolderStrategy =
            SecurityContextHolder.getContextHolderStrategy();

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final LogoutHandler logoutHandler;

    SessionLogin(AuthenticationManager authenticationManager,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SecurityContextRepository securityContextRepository, LogoutHandler logoutHandler) {
        this.authenticationManager = authenticationManager;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
        this.logoutHandler = logoutHandler;
    }

    /**
     * Checks the username and password, and logs the user in.
     *
     * @throws AuthenticationException for a wrong username or password, the same for both
     */
    UserResponse logIn(String username, String password, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(username, password));
        start(authentication, request, response);
        return ((AuthenticatedUser) authentication.getPrincipal()).toResponse();
    }

    /**
     * Logs in a user who just signed up, without checking the password again: bcrypt takes about 100 ms on purpose.
     */
    void logIn(UserResponse user, HttpServletRequest request, HttpServletResponse response) {
        AuthenticatedUser principal = AuthenticatedUser.of(user);
        start(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()),
                request, response);
    }

    void logOut(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        logoutHandler.logout(request, response, authentication);
    }

    private void start(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
        SecurityContext context = securityContextHolderStrategy.createEmptyContext();
        context.setAuthentication(authentication);
        securityContextHolderStrategy.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }
}
