package org.srt.chess.user;

import org.junit.jupiter.api.Test;
import org.srt.chess.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stores users against a Testcontainers Postgres with the Flyway schema. {@code @DataJpaTest} rolls back each test's
 * transaction at the end.
 */
@DataJpaTest
@Import(TestcontainersConfiguration.class)
class UserRepositoryTests {

    @Autowired
    UserRepository userRepository;

    @Test
    void findsAUsernameInAnyLetterCase() {
        userRepository.saveAndFlush(new User("Serhat", "{bcrypt}hash"));

        assertThat(userRepository.existsByUsernameInAnyCase("serhat")).isTrue();
        assertThat(userRepository.existsByUsernameInAnyCase("SERHAT")).isTrue();
        assertThat(userRepository.existsByUsernameInAnyCase("serhat2")).isFalse();
    }

    @Test
    void storesTheUsernameAsTypedWithItsCreationTime() {
        User user = userRepository.saveAndFlush(new User("MixedCase", "{bcrypt}hash"));

        assertThat(userRepository.findById(user.id())).get()
                .satisfies(found -> {
                    assertThat(found.username()).isEqualTo("MixedCase");
                    assertThat(found.createdAt()).isNotNull();
                });
    }

    /**
     * The safety net for two sign-ups racing each other: both pass the service's check, the index refuses the second.
     * {@link UserExceptionHandler} recognizes the violation by the index's name.
     */
    @Test
    void uniqueIndexRefusesTheSameNameInAnotherLetterCase() {
        userRepository.saveAndFlush(new User("Racer", "{bcrypt}hash"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("RACER", "{bcrypt}hash")))
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, exception ->
                        assertThat(UserExceptionHandler.violatesUsernameUnique(exception)).isTrue());
    }
}
