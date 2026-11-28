package com.promptguard.security;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptLimiterTest {

    @Test
    void fiveAttemptsPerMinutePerEmailIgnoringCase() {
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(() -> 0L);
        for (int i = 0; i < 5; i++) {
            limiter.recordAttempt("Alice@Acme.com");
        }
        assertThatThrownBy(() -> limiter.recordAttempt("alice@acme.com "))
                .isInstanceOf(TooManyLoginAttemptsException.class);

        limiter.recordAttempt("bob@acme.com");   // other accounts are unaffected
    }

    /** Memory safety: emails that stopped trying are forgotten, so the map can't grow forever. */
    @Test
    void idleEmailsAreForgotten() {
        AtomicLong now = new AtomicLong(0);
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(now::get);
        limiter.recordAttempt("a@x.com");
        limiter.recordAttempt("b@x.com");
        assertThat(limiter.trackedEmails()).isEqualTo(2);

        now.set(TimeUnit.MINUTES.toNanos(2));   // buckets refill completely
        limiter.forgetIdleEmails();

        assertThat(limiter.trackedEmails()).isZero();
    }
}
