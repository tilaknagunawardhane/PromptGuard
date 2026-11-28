package com.promptguard.limits;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The Lua script itself is verified against real Redis in the live test.
 * Here: how Java interprets the script's answer, and the fallback when Redis is down.
 */
class RedisRateLimiterTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisRateLimiter limiter = new RedisRateLimiter(redis, 2);

    @SuppressWarnings("unchecked")   // RedisScript<List> is a raw type; fine in a test
    private void scriptReturns(long allowed, long waitMs) {
        when(redis.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(List.of(allowed, waitMs));
    }

    @Test
    void allowedWhenScriptSaysSo() {
        scriptReturns(1, 0);
        limiter.acquire(1L);   // no exception
    }

    @Test
    void refusedWithRetryAfterRoundedUpToSeconds() {
        scriptReturns(0, 1500);   // 1.5 s → Retry-After 2

        assertThatThrownBy(() -> limiter.acquire(1L))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(e -> assertThat(((RateLimitExceededException) e).getRetryAfterSeconds()).isEqualTo(2));
    }

    @Test
    @SuppressWarnings("unchecked")
    void fallsBackToInMemoryLimitsWhenRedisIsDown() {
        when(redis.execute(any(RedisScript.class), anyList(), anyString()))
                .thenThrow(new RedisConnectionFailureException("down"));

        limiter.acquire(1L);
        limiter.acquire(1L);   // limit 2 still enforced by the in-memory fallback
        assertThatThrownBy(() -> limiter.acquire(1L)).isInstanceOf(RateLimitExceededException.class);
    }
}
