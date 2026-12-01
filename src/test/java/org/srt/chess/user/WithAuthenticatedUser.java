package org.srt.chess.user;

import org.springframework.security.test.context.support.WithSecurityContext;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Runs a web layer test as a logged-in user, like {@code @WithMockUser}, but with our own principal: controllers that
 * take {@code @AuthenticationPrincipal AuthenticatedUser} get one, where {@code @WithMockUser} would give them
 * {@code null}.
 */
@Retention(RetentionPolicy.RUNTIME)
@WithSecurityContext(factory = WithAuthenticatedUserSecurityContextFactory.class)
public @interface WithAuthenticatedUser {

    String username() default "test_user";
}
