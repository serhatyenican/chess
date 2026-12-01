package org.srt.chess.user;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads an account for Spring Security's password check (ADR 0019), by its username in any letter case.
 * <p>
 * An unknown name throws {@link UsernameNotFoundException}, which Spring Security turns into the same "bad
 * credentials" as a wrong password, and it still runs a bcrypt check, so the answer takes as long. Nobody learns which
 * names exist by logging in.
 */
@Service
class AccountUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    AccountUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        return userRepository.findByUsernameInAnyCase(username)
                .map(AuthenticatedUser::forLogin)
                .orElseThrow(() -> new UsernameNotFoundException("No account with this username"));
    }
}
