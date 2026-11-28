package com.promptguard.security;

import com.promptguard.entity.AppUser;
import com.promptguard.entity.UserSession;
import com.promptguard.repository.UserSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Dashboard sessions: create on login, check on every request, delete on logout or expiry.
 *
 * <pre>
 *   login OK  → token "pgs_Xb3k..." (random, 256 bits) → only SHA-256(token) is stored
 *   request   → Authorization: Bearer pgs_...  → hash → look up → not expired? user active?
 *   logout    → delete the row → token dead immediately
 * </pre>
 * Same storage idea as API keys (Phase 2): a stolen database doesn't reveal usable tokens.
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    public static final String PREFIX = "pgs_";

    private final UserSessionRepository repository;
    private final ApiKeyService tokens;
    private final Clock clock;
    private final Duration lifetime;

    public SessionService(UserSessionRepository repository, ApiKeyService tokens, Clock clock,
                          @Value("${promptguard.session.hours:8}") long hours) {
        this.repository = repository;
        this.tokens = tokens;
        this.clock = clock;
        this.lifetime = Duration.ofHours(hours);
    }

    /** A new session for a user whose password was just verified. */
    public record NewSession(String token, Instant expiresAt) {
    }

    @Transactional
    public NewSession create(AppUser user) {
        String token = tokens.generateToken(PREFIX);
        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(lifetime);
        repository.save(new UserSession(user, tokens.hash(token), now, expiresAt));
        return new NewSession(token, expiresAt);
    }

    /** Used by the auth filter. Empty = unknown, expired, or deactivated user. */
    @Transactional(readOnly = true)
    public Optional<AuthenticatedUser> authenticate(String token) {
        if (token == null || !token.startsWith(PREFIX) || token.length() > 200) {
            return Optional.empty();
        }
        Instant now = Instant.now(clock);
        return repository.findWithUserByTokenHash(tokens.hash(token))
                .filter(session -> !session.isExpired(now))
                .map(UserSession::getUser)
                .filter(AppUser::isActive)
                .map(AuthenticatedUser::from);
    }

    @Transactional
    public void logout(String token) {
        if (token != null && token.startsWith(PREFIX)) {
            repository.deleteByTokenHash(tokens.hash(token));
        }
    }

    /**
     * {@code @Scheduled}: Spring runs this automatically every hour (enabled by @EnableScheduling
     * in SchedulingConfig). Expired sessions are already rejected; this just keeps the table small.
     */
    @Scheduled(fixedRateString = "PT1H", initialDelayString = "PT5M")
    @Transactional
    public void deleteExpiredSessions() {
        int deleted = repository.deleteExpired(Instant.now(clock));
        if (deleted > 0) {
            log.info("Deleted {} expired dashboard session(s)", deleted);
        }
    }
}
