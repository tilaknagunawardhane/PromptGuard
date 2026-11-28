package com.promptguard.limits;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Token buckets stored in REDIS, so every server instance shares the same counts:
 * with 3 instances a user still gets 60/min in total, not 60 per instance.
 *
 * <p>The bucket logic runs inside Redis as a Lua script (resources/scripts/token_bucket.lua),
 * which Redis executes atomically. See the comments in that file.
 *
 * <p><b>If Redis is down</b> we fall back to an in-memory limiter instead of failing the request.
 * Trade-off ("fail open"): during the outage limits are per instance (looser), but employees can
 * keep working. The alternative ("fail closed": refuse everything) would turn a cache outage into
 * a full product outage.
 */
@Component
@ConditionalOnProperty(name = "promptguard.redis.enabled", havingValue = "true")
public class RedisRateLimiter implements RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RedisRateLimiter.class);
    static final String KEY_PREFIX = "pg:rl:";

    private final StringRedisTemplate redis;
    private final int requestsPerMinute;
    private final InMemoryRateLimiter fallback;
    private final DefaultRedisScript<List> script;   // raw List: Redis returns a list of Longs

    public RedisRateLimiter(StringRedisTemplate redis,
                            @Value("${promptguard.rate-limit.requests-per-minute:60}") int requestsPerMinute) {
        this.redis = redis;
        this.requestsPerMinute = requestsPerMinute;
        this.fallback = new InMemoryRateLimiter(requestsPerMinute);
        this.script = new DefaultRedisScript<>();
        this.script.setLocation(new ClassPathResource("scripts/token_bucket.lua"));
        this.script.setResultType(List.class);
    }

    @Override
    public void acquire(Long userId) {
        List<?> result;
        try {
            result = redis.execute(script, List.of(KEY_PREFIX + userId), String.valueOf(requestsPerMinute));
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for rate limiting, using in-memory fallback: {}", e.getClass().getSimpleName());
            fallback.acquire(userId);
            return;
        }

        long allowed = ((Number) result.get(0)).longValue();   // cast: we know Redis returns numbers
        if (allowed == 0) {
            long waitMs = ((Number) result.get(1)).longValue();
            long seconds = Math.max(1, (waitMs + 999) / 1000);   // round up to whole seconds
            throw new RateLimitExceededException(requestsPerMinute, seconds);
        }
    }

    @Override
    public int requestsPerMinute() {
        return requestsPerMinute;
    }
}
