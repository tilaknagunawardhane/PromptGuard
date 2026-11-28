package com.promptguard.security;

import com.promptguard.dto.LoginResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.entity.Role;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.repository.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private AppUserRepository users;
    private SessionService sessions;
    private PasswordEncoder encoder;
    private AuthService auth;
    private AppUser alice;

    @BeforeEach
    void setUp() {
        users = mock(AppUserRepository.class);
        sessions = mock(SessionService.class);
        // Strength 4 instead of 12: same algorithm, much faster tests.
        // spy() = a REAL object whose calls we can still verify.
        encoder = spy(new BCryptPasswordEncoder(4));
        auth = new AuthService(users, encoder, sessions, new LoginAttemptLimiter());

        alice = new AppUser("alice@acme.com", "Alice", Role.ADMIN, null);
        alice.setPasswordHash(encoder.encode("correct horse battery"));
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("alice@acme.com")).thenReturn(Optional.of(alice));
        when(sessions.create(any())).thenReturn(new SessionService.NewSession("pgs_token", Instant.EPOCH));
    }

    @Test
    void correctPasswordCreatesASession() {
        LoginResponse response = auth.login("alice@acme.com", "correct horse battery");

        assertThat(response.token()).isEqualTo("pgs_token");
        assertThat(response.user().email()).isEqualTo("alice@acme.com");
    }

    @Test
    void wrongPasswordIsRejectedWithoutASession() {
        assertThatThrownBy(() -> auth.login("alice@acme.com", "wrong"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
        verify(sessions, never()).create(any());
    }

    /** Timing-attack protection: BCrypt runs even when the email doesn't exist. */
    @Test
    void unknownEmailStillRunsBcryptAndGivesTheSameMessage() {
        assertThatThrownBy(() -> auth.login("nobody@acme.com", "whatever"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
        verify(encoder).matches(eq("whatever"), anyString());   // compared against the dummy hash
    }

    @Test
    void userWithoutPasswordOrDeactivatedCannotLogIn() {
        AppUser noPassword = new AppUser("np@acme.com", "No Password", Role.EMPLOYEE, null);
        when(users.findByEmailIgnoreCase("np@acme.com")).thenReturn(Optional.of(noPassword));
        assertThatThrownBy(() -> auth.login("np@acme.com", "anything")).isInstanceOf(InvalidCredentialsException.class);

        alice.setActive(false);
        assertThatThrownBy(() -> auth.login("alice@acme.com", "correct horse battery"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void sixthAttemptWithinAMinuteIsThrottled() {
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> auth.login("alice@acme.com", "guess")).isInstanceOf(InvalidCredentialsException.class);
        }
        assertThatThrownBy(() -> auth.login("ALICE@acme.com", "correct horse battery"))   // other case: same email
                .isInstanceOf(TooManyLoginAttemptsException.class);
    }

    @Test
    void firstPasswordNeedsNoCurrentPasswordButChangingOneDoes() {
        AppUser bob = new AppUser("bob@acme.com", "Bob", Role.EMPLOYEE, null);
        when(users.findById(2L)).thenReturn(Optional.of(bob));

        auth.changePassword(2L, null, "first-password-123");
        assertThat(encoder.matches("first-password-123", bob.getPasswordHash())).isTrue();

        assertThatThrownBy(() -> auth.changePassword(2L, "wrong", "second-password-123"))
                .isInstanceOf(InvalidRequestException.class);
        auth.changePassword(2L, "first-password-123", "second-password-123");
        assertThat(encoder.matches("second-password-123", bob.getPasswordHash())).isTrue();
    }

    @Test
    void passwordsOver72BytesAreRefused() {
        when(users.findById(3L)).thenReturn(Optional.of(new AppUser("c@acme.com", "C", Role.EMPLOYEE, null)));
        String fortyLetters = "é".repeat(40);   // 40 characters but 80 BYTES in UTF-8

        assertThatThrownBy(() -> auth.changePassword(3L, null, fortyLetters))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("72 bytes");
    }
}
