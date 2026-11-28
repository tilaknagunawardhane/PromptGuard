package com.promptguard.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Provides a {@link Clock} bean: "what time is it?" as an injectable object.
 *
 * <p>Code that calls {@code Instant.now()} directly is hard to test: you can't make "now" be
 * November 30th at 23:59 to test month boundaries. Code that asks a Clock can be given
 * {@code Clock.fixed(...)} in a test. Production gets the real system clock in UTC.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
