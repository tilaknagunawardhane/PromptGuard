package com.promptguard.limits;

/**
 * Per-user rate limiting. Since Phase 5 an INTERFACE with two implementations:
 * <ul>
 *   <li>{@link InMemoryRateLimiter}: buckets in this server's memory (REDIS_ENABLED=false)</li>
 *   <li>{@link RedisRateLimiter}: buckets in Redis, shared by ALL server instances (REDIS_ENABLED=true)</li>
 * </ul>
 * GatewayService only knows this interface, so switching is pure configuration
 * ("program to an interface, not an implementation").
 */
public interface RateLimiter {

    /**
     * Take one request slot for this user, or throw.
     *
     * @throws RateLimitExceededException when the user has no tokens left
     */
    void acquire(Long userId);

    int requestsPerMinute();
}
