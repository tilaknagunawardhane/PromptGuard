package com.promptguard.limits;

/**
 * Too many requests from one user → HTTP 429 with a {@code Retry-After} header.
 */
public class RateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(int limitPerMinute, long retryAfterSeconds) {
        super("Rate limit exceeded: at most " + limitPerMinute + " requests per minute. Retry in "
                + retryAfterSeconds + "s.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
