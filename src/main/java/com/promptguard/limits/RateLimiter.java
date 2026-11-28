package com.promptguard.limits;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * One {@link TokenBucket} per user, kept in memory.
 *
 * <p><b>Why {@code ConcurrentHashMap}?</b> Many request threads read and add buckets at the same
 * time. A normal {@code HashMap} can corrupt itself under concurrent writes. ConcurrentHashMap is
 * built for this, and {@code computeIfAbsent} is ATOMIC: if two threads ask for a new user's bucket
 * at the same moment, exactly one bucket is created and both get that same one.
 *
 * <p><b>Known limitation:</b> buckets live in THIS server's memory. With 3 server instances, each
 * allows 60/min, so 180 in total. A shared store (Redis, Phase 5) fixes that. Fine for one instance.
 */
@Component
public class RateLimiter {

    private final int requestsPerMinute;
    private final LongSupplier clock;   // a function returning "now" in nanoseconds
    private final ConcurrentMap<Long, TokenBucket> buckets = new ConcurrentHashMap<>();

    /**
     * The constructor Spring uses. With TWO constructors, Spring wouldn't know which to call,
     * so {@code @Autowired} marks this one.
     * {@code System::nanoTime} is a method reference used as a LongSupplier.
     */
    @Autowired
    public RateLimiter(@Value("${promptguard.rate-limit.requests-per-minute:60}") int requestsPerMinute) {
        this(requestsPerMinute, System::nanoTime);
    }

    /** For tests: pass a fake clock to control time. Package-private (no modifier). */
    RateLimiter(int requestsPerMinute, LongSupplier clock) {
        this.requestsPerMinute = requestsPerMinute;
        this.clock = clock;
    }

    /**
     * Take one request slot for this user, or throw.
     *
     * @throws RateLimitExceededException when the user has no tokens left
     */
    public void acquire(Long userId) {
        long now = clock.getAsLong();
        TokenBucket bucket = buckets.computeIfAbsent(userId, id -> new TokenBucket(requestsPerMinute, now));
        if (!bucket.tryConsume(now)) {
            long waitNanos = bucket.nanosUntilNextToken(now);
            // Round UP to whole seconds (Retry-After uses seconds); always at least 1.
            long seconds = Math.max(1, TimeUnit.NANOSECONDS.toSeconds(waitNanos + 999_999_999L));
            throw new RateLimitExceededException(requestsPerMinute, seconds);
        }
    }

    public int requestsPerMinute() {
        return requestsPerMinute;
    }
}
