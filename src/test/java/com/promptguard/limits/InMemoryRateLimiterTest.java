package com.promptguard.limits;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryRateLimiterTest {

    @Test
    void eachUserHasTheirOwnLimit() {
        AtomicLong now = new AtomicLong(0);   // a fake clock we control
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(2, now::get);

        limiter.acquire(1L);
        limiter.acquire(1L);
        assertThatThrownBy(() -> limiter.acquire(1L))
                .isInstanceOf(RateLimitExceededException.class)
                .satisfies(e -> assertThat(((RateLimitExceededException) e).getRetryAfterSeconds()).isPositive());

        limiter.acquire(2L);   // user 2 is unaffected by user 1
    }

    @Test
    void recoversAfterWaiting() {
        AtomicLong now = new AtomicLong(0);
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(1, now::get);   // 1 per minute
        limiter.acquire(1L);

        now.set(TimeUnit.SECONDS.toNanos(61));   // "wait" 61 seconds instantly
        limiter.acquire(1L);                     // no exception
    }

    /**
     * Concurrency test: 50 threads hit the SAME user's limit (capacity 10) at the same moment.
     * Exactly 10 must succeed. Without synchronized/ConcurrentHashMap this would sometimes let
     * more through, or create several buckets for one user.
     */
    @Test
    void isCorrectUnderConcurrentAccess() throws InterruptedException {
        InMemoryRateLimiter limiter = new InMemoryRateLimiter(10, () -> 0L);   // frozen time: no refill
        AtomicInteger allowed = new AtomicInteger();          // thread-safe counter
        CountDownLatch startGun = new CountDownLatch(1);      // makes all threads start together
        ExecutorService pool = Executors.newFixedThreadPool(50);

        for (int i = 0; i < 50; i++) {
            pool.submit(() -> {
                startGun.await();
                try {
                    limiter.acquire(7L);
                    allowed.incrementAndGet();
                } catch (RateLimitExceededException ignored) {
                    // expected for 40 of the 50
                }
                return null;
            });
        }
        startGun.countDown();                     // GO!
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(allowed.get()).isEqualTo(10);
    }
}
