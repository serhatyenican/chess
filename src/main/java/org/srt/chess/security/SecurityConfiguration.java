package org.srt.chess.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Spring Security's setup (ADR 0019).
 * <p>
 * For now every request is let through, and only signing up needs a CSRF token, so the games and the frontend work as
 * in v3 until login is required everywhere (#199).
 * <p>
 * CSRF in the single-page-app style ({@code csrf.spa()}): the token goes to the browser in the {@code XSRF-TOKEN}
 * cookie, which JavaScript may read, and comes back in the {@code X-XSRF-TOKEN} header. Another site can make the
 * browser send our cookies, but can't read them, so it can't send the header. The token is loaded on every request,
 * so the cookie is there after the frontend's first request, whatever it was.
 * <p>
 * A refused token is answered by Spring MVC's exception handling instead of Spring Security's empty 403, so it is a
 * problem detail like every other error ({@link SecurityExceptionHandler}).
 * <p>
 * Public, so web layer tests ({@code @WebMvcTest}) can import it; they don't load it by themselves, and would get Spring
 * Security's default setup instead.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver) {
        return http
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .csrf(csrf -> csrf
                        .spa()
                        .requireCsrfProtectionMatcher(
                                PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/users")))
                .exceptionHandling(exceptions -> exceptions.accessDeniedHandler((request, response, exception) ->
                        handlerExceptionResolver.resolveException(request, response, null, exception)))
                .build();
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
