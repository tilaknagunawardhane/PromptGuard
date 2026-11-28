package com.promptguard.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} methods (e.g. hourly cleanup of expired sessions and old
 * login-attempt counters). Without this annotation those methods would never run.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
