package com.promptguard.security;

import com.promptguard.limits.TokenBucket;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Brute-force protection: at most 5 login attempts per minute per email address.
 *
 * <p>Without it, an attacker could try thousands of passwords per minute against one account.
 * Reuses the {@link TokenBucket} from Phase 4 (5 tokens, refilled at 5 per minute).
 *
 * <p><b>Memory safety:</b> attackers can send logins for millions of random emails, and a map that
 * only grows would eventually exhaust memory (a denial-of-service). A scheduled job removes
 * buckets that have refilled completely: those emails have nothing left to remember.
 *
 * <p>Limitation: counted per instance, in memory. Moving it to Redis (like the gateway limiter)
 * is an exercise.
 */
@Component
public class LoginAttemptLimiter {

    static final int ATTEMPTS_PER_MINUTE = 5;

    private final ConcurrentMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    @Autowired
    public LoginAttemptLimiter() {
        this(System::nanoTime);
    }

    LoginAttemptLimiter(LongSupplier clock) {
        this.clock = clock;
    }

    /** @throws TooManyLoginAttemptsException after 5 attempts within a minute for this email */
    public void recordAttempt(String email) {
        long now = clock.getAsLong();
        String key = email.trim().toLowerCase(Locale.ROOT);
        TokenBucket bucket = buckets.computeIfAbsent(key, k -> new TokenBucket(ATTEMPTS_PER_MINUTE, now));
        if (!bucket.tryConsume(now)) {
            long seconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(bucket.nanosUntilNextToken(now) + 999_999_999L));
            throw new TooManyLoginAttemptsException(seconds);
        }
    }

    /** Every 10 minutes: forget emails whose bucket is full again. removeIf is safe on a ConcurrentHashMap. */
    @Scheduled(fixedRateString = "PT10M")
    public void forgetIdleEmails() {
        long now = clock.getAsLong();
        buckets.values().removeIf(bucket -> bucket.available(now) >= ATTEMPTS_PER_MINUTE);
    }

    int trackedEmails() {
        return buckets.size();
    }
}
