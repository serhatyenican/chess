package org.srt.chess.user;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates user accounts (ADR 0019).
 */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Creates an account with the bcrypt hash of the password. The request is already validated.
     * <p>
     * The check for a taken name gives the usual answer. Two sign-ups with the same name at the same moment can both
     * pass it; then the unique index refuses the second one, which {@link UserExceptionHandler} also answers with 409.
     *
     * @throws UsernameTakenException if an account has this username, in any letter case
     */
    @Transactional
    public UserResponse signUp(String username, String password) {
        if (userRepository.existsByUsernameInAnyCase(username)) {
            throw new UsernameTakenException(username);
        }
        User user = userRepository.save(new User(username, passwordEncoder.encode(password)));
        return UserResponse.of(user);
    }
}
