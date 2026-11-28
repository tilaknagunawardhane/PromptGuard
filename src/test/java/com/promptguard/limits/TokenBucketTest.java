package com.promptguard.limits;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Time is passed in as numbers, so we can "fast-forward" without Thread.sleep(). */
class TokenBucketTest {

    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);

    @Test
    void allowsABurstUpToCapacityThenRefuses() {
        TokenBucket bucket = new TokenBucket(3, 0);

        assertThat(bucket.tryConsume(0)).isTrue();
        assertThat(bucket.tryConsume(0)).isTrue();
        assertThat(bucket.tryConsume(0)).isTrue();
        assertThat(bucket.tryConsume(0)).isFalse();   // 4th request at the same instant
    }

    @Test
    void refillsSmoothlyOverTime() {
        TokenBucket bucket = new TokenBucket(60, 0);   // 60/min = 1 token per second
        for (int i = 0; i < 60; i++) {
            bucket.tryConsume(0);
        }
        assertThat(bucket.tryConsume(0)).isFalse();

        assertThat(bucket.tryConsume(SECOND / 2)).isFalse();   // half a token after 0.5 s
        assertThat(bucket.tryConsume(SECOND)).isTrue();        // one full token after 1 s
        assertThat(bucket.tryConsume(SECOND)).isFalse();
    }

    @Test
    void neverExceedsCapacityEvenAfterLongIdle() {
        TokenBucket bucket = new TokenBucket(5, 0);

        assertThat(bucket.available(3600 * SECOND)).isEqualTo(5);   // an hour idle → still only 5
    }

    @Test
    void reportsWaitTimeForNextToken() {
        TokenBucket bucket = new TokenBucket(60, 0);
        for (int i = 0; i < 60; i++) {
            bucket.tryConsume(0);
        }
        assertThat(bucket.nanosUntilNextToken(0)).isBetween(SECOND - 10, SECOND + 10);
    }

    @Test
    void rejectsInvalidCapacity() {
        assertThatThrownBy(() -> new TokenBucket(0, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
