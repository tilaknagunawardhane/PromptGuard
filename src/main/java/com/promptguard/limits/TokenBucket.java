package com.promptguard.limits;

/**
 * The TOKEN BUCKET algorithm, the classic way to rate-limit.
 *
 * <pre>
 *   Picture a bucket holding at most 60 tokens.
 *   • Every request takes 1 token. No token left → request refused (HTTP 429).
 *   • Tokens drip back in at a steady rate: 60 per minute = one per second.
 * </pre>
 * Why not simply "count requests per calendar minute"? With a fixed window, a user could send 60
 * requests at 10:00:59 and 60 more at 10:01:00, so 120 in two seconds. The bucket refills
 * smoothly, which allows short bursts (up to the capacity) but never more than the rate on average.
 *
 * <p><b>Thread safety:</b> two requests from the same user can arrive at the same moment on two
 * threads. Without protection both might read "1 token left", both take it, and we'd allow 2.
 * {@code synchronized} lets only ONE thread at a time run these methods on the same bucket
 * object; the other waits a few nanoseconds. Each user has their own bucket, so different users
 * never wait for each other.
 *
 * <p>Time is passed IN ({@code nowNanos}) rather than read inside. That makes the class
 * deterministic and easy to test: a test can pretend 30 seconds passed without sleeping.
 */
public class TokenBucket {

    private final int capacity;
    private final double tokensPerNano;   // refill speed
    private double tokens;                // double: refills happen in fractions of a token
    private long lastRefillNanos;

    /**
     * @param capacity        max tokens (= max burst), also the refill amount per minute
     * @param createdAtNanos  current time; the bucket starts full
     */
    public TokenBucket(int capacity, long createdAtNanos) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        this.capacity = capacity;
        this.tokensPerNano = capacity / 60_000_000_000.0;   // capacity per 60 seconds, in nanoseconds
        this.tokens = capacity;
        this.lastRefillNanos = createdAtNanos;
    }

    /** Take one token if available. */
    public synchronized boolean tryConsume(long nowNanos) {
        refill(nowNanos);
        if (tokens >= 1) {
            tokens -= 1;
            return true;
        }
        return false;
    }

    /** How long until the next token arrives (for the HTTP Retry-After header). */
    public synchronized long nanosUntilNextToken(long nowNanos) {
        refill(nowNanos);
        if (tokens >= 1) {
            return 0;
        }
        return (long) Math.ceil((1 - tokens) / tokensPerNano);
    }

    /** Whole tokens left right now. */
    public synchronized int available(long nowNanos) {
        refill(nowNanos);
        return (int) tokens;   // cast double → int drops the fraction
    }

    /** Add the tokens earned since the last refill, never above capacity. */
    private void refill(long nowNanos) {
        long elapsed = Math.max(0, nowNanos - lastRefillNanos);
        tokens = Math.min(capacity, tokens + elapsed * tokensPerNano);
        lastRefillNanos = nowNanos;
    }
}
