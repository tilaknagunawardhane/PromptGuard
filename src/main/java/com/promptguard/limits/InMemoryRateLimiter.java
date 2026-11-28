package com.promptguard.limits;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * One {@link TokenBucket} per user, kept in THIS server's memory.
 *
 * <p><b>Why {@code ConcurrentHashMap}?</b> Many request threads read and add buckets at the same
 * time. A normal {@code HashMap} can corrupt itself under concurrent writes. ConcurrentHashMap is
 * built for this, and {@code computeIfAbsent} is ATOMIC: if two threads ask for a new user's bucket
 * at the same moment, exactly one bucket is created and both get that same one.
 *
 * <p>Active when Redis is off. Also used by {@link RedisRateLimiter} as its fallback when Redis is
 * unreachable. With several server instances, each one counts separately; that's why Redis exists.
 */
@Component
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryRateLimiter implements RateLimiter {

    private final int requestsPerMinute;
    private final LongSupplier clock;   // a function returning "now" in nanoseconds
    private final ConcurrentMap<Long, TokenBucket> buckets = new ConcurrentHashMap<>();

    /**
     * The constructor Spring uses. With TWO constructors, Spring wouldn't know which to call,
     * so {@code @Autowired} marks this one.
     * {@code System::nanoTime} is a method reference used as a LongSupplier.
     */
    @Autowired
    public InMemoryRateLimiter(@Value("${promptguard.rate-limit.requests-per-minute:60}") int requestsPerMinute) {
        this(requestsPerMinute, System::nanoTime);
    }

    /** For tests: pass a fake clock to control time. Package-private (no modifier). */
    InMemoryRateLimiter(int requestsPerMinute, LongSupplier clock) {
        this.requestsPerMinute = requestsPerMinute;
        this.clock = clock;
    }

    @Override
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

    @Override
    public int requestsPerMinute() {
        return requestsPerMinute;
    }
}
