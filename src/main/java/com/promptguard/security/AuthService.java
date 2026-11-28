package com.promptguard.security;

import com.promptguard.dto.LoginResponse;
import com.promptguard.dto.UserResponse;
import com.promptguard.entity.AppUser;
import com.promptguard.exception.InvalidRequestException;
import com.promptguard.exception.ResourceNotFoundException;
import com.promptguard.repository.AppUserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Email + password login for the dashboard, and password changes.
 *
 * <h2>Login steps</h2>
 * <ol>
 *   <li>Brute-force check: max 5 attempts/minute per email → 429</li>
 *   <li>Find the user. ALWAYS run a BCrypt comparison, even when the email doesn't exist
 *       (against a dummy hash). Otherwise "unknown email" answers in 1 ms and "wrong password"
 *       in 200 ms, and an attacker could time the responses to discover which emails have
 *       accounts (a "timing attack").</li>
 *   <li>Any failure → the same 401 "Invalid email or password".</li>
 *   <li>Success → a new session token.</li>
 * </ol>
 */
@Service
public class AuthService {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final LoginAttemptLimiter attemptLimiter;
    private final String dummyHash;

    public AuthService(AppUserRepository userRepository, PasswordEncoder passwordEncoder,
                       SessionService sessionService, LoginAttemptLimiter attemptLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.attemptLimiter = attemptLimiter;
        // Computed once at startup; used to make "unknown email" take as long as "wrong password".
        this.dummyHash = passwordEncoder.encode("dummy-password-for-constant-time-login");
    }

    @Transactional
    public LoginResponse login(String email, String password) {
        attemptLimiter.recordAttempt(email);

        Optional<AppUser> found = userRepository.findByEmailIgnoreCase(email.trim());
        String hash = found.map(AppUser::getPasswordHash).orElse(null);

        // matches() runs the slow BCrypt comparison. Same amount of work on every path.
        boolean passwordOk = passwordEncoder.matches(password, hash != null ? hash : dummyHash) && hash != null;

        if (!passwordOk || !found.get().isActive()) {
            throw new InvalidCredentialsException();
        }
        AppUser user = found.get();
        SessionService.NewSession session = sessionService.create(user);
        return new LoginResponse(session.token(), session.expiresAt(), UserResponse.from(user));
    }

    public void logout(String token) {
        sessionService.logout(token);
    }

    /**
     * Set or change your own password. If one is already set, the current one must be given:
     * someone who grabbed an unlocked laptop with an open session can't silently take over the account.
     */
    @Transactional
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            // 72 CHARACTERS can be more than 72 BYTES with non-English letters; BCrypt counts bytes.
            throw new InvalidRequestException("newPassword is too long (BCrypt uses at most 72 bytes)");
        }
        AppUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (user.getPasswordHash() != null
                && (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash()))) {
            throw new InvalidRequestException("currentPassword is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));   // dirty checking saves it
    }
}
