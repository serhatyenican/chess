package org.srt.chess.security;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.CompositeLogoutHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.util.List;

/**
 * Spring Security's setup (ADR 0019).
 * <p>
 * <b>Everything needs login</b>, except signing up, logging in, asking who is logged in, the health check, and the
 * OpenAPI spec with Swagger UI. A request without login gets 401, never a redirect to a login page. Error dispatches
 * (Spring Boot forwarding an unhandled exception to {@code /error}) are open too, so a 500 on an open endpoint stays a
 * 500 instead of becoming a 401.
 * <p>
 * <b>CSRF</b> in the single-page-app style ({@code csrf.spa()}): the token goes to the browser in the
 * {@code XSRF-TOKEN} cookie, which JavaScript may read, and comes back in the {@code X-XSRF-TOKEN} header on every
 * {@code POST}, {@code PATCH} and {@code DELETE}. Another site can make the browser send our cookies, but can't read
 * them, so it can't send the header. The token is loaded on every request, so the cookie is there after the
 * frontend's first request, whatever it was.
 * <p>
 * <b>STOMP</b>: the WebSocket handshake at {@code /api/ws} is an ordinary {@code GET}, so it needs login like any
 * request. Its messages aren't checked by Spring Security (no {@code @EnableWebSocketSecurity}), so {@code CONNECT}
 * needs no CSRF token: browsers only subscribe, and moves go over REST (ADR 0019, option 2).
 * <p>
 * <b>Login and logout</b> are our own JSON endpoints, not Spring's form login, so the beans they need are declared
 * here, the same ones the filter chain uses.
 * <p>
 * Refusals are answered by Spring MVC's exception handling instead of Spring Security's empty 401 and 403, so they are
 * problem details like every other error ({@link SecurityExceptionHandler}).
 * <p>
 * Public, so web layer tests ({@code @WebMvcTest}) can import it; they don't load it by themselves, and would get
 * Spring Security's default setup instead.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokenRepository,
            SecurityContextRepository securityContextRepository,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver) {
        return http
                .authorizeHttpRequests(requests -> requests
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/users", "/api/session").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/session").permitAll()
                        .requestMatchers("/actuator/health", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        .anyRequest().authenticated())
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                handlerExceptionResolver.resolveException(request, response, null, exception))
                        .accessDeniedHandler((request, response, exception) ->
                                handlerExceptionResolver.resolveException(request, response, null, exception)))
                .build();
    }

    /**
     * The {@code XSRF-TOKEN} cookie, readable by JavaScript ({@code HttpOnly} off). One instance, shared by the filter
     * chain, the login and the logout (which both replace the token).
     */
    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    /**
     * Keeps the login in the HTTP session between requests, and in a request attribute within one request.
     */
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new DelegatingSecurityContextRepository(new RequestAttributeSecurityContextRepository(),
                new HttpSessionSecurityContextRepository());
    }

    /**
     * What happens to the session on login: it gets a new id, so an id planted in the browser before is useless
     * (session fixation), and the browser gets a new CSRF token.
     * <p>
     * By default the CSRF strategy only clears the old token's cookie, and creates the new one when something first
     * reads it, which nothing does during a login. The login's answer would then leave the browser without a token,
     * and the frontend's next {@code POST} would fail. Without a request attribute name the handler creates the token
     * at once, as {@code csrf.spa()} does for every other request, so the answer sets the new cookie.
     */
    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        XorCsrfTokenRequestAttributeHandler createTokenAtOnce = new XorCsrfTokenRequestAttributeHandler();
        createTokenAtOnce.setCsrfRequestAttributeName(null);
        CsrfAuthenticationStrategy csrfStrategy = new CsrfAuthenticationStrategy(csrfTokenRepository);
        csrfStrategy.setRequestHandler(createTokenAtOnce);
        return new CompositeSessionAuthenticationStrategy(List.of(new ChangeSessionIdAuthenticationStrategy(),
                csrfStrategy));
    }

    /**
     * What happens on logout: the session ends, and the browser gets a new CSRF token.
     * <p>
     * Spring's {@code CsrfLogoutHandler} only clears the token's cookie, like the login's default strategy. The
     * frontend then shows the login page, whose next request is a {@code POST}, which would fail without a token. So
     * the answer sets a new one, as the login's answer does: every answer that changes who is logged in leaves the
     * browser a token that works.
     */
    @Bean
    LogoutHandler logoutHandler(CsrfTokenRepository csrfTokenRepository) {
        LogoutHandler newCsrfToken = (request, response, authentication) ->
                csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
        return new CompositeLogoutHandler(new SecurityContextLogoutHandler(), newCsrfToken);
    }

    /**
     * Checks a username and password against the accounts. It hides whether the username exists: an unknown name is
     * the same "bad credentials" as a wrong password.
     */
    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    /**
     * Hashes passwords with bcrypt, and writes the algorithm in front of the hash ({@code {bcrypt}$2a$10$...}), so a
     * later change of algorithm can still check the old hashes.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
