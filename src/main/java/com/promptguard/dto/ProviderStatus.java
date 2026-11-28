package com.promptguard.dto;

/**
 * {@code GET /api/v1/providers}: one entry per provider in the routing order.
 *
 * @param circuitState CLOSED (healthy), OPEN (skipped), HALF_OPEN (being tested)
 * @param failureRate  % of recent calls that failed; -1 until enough calls were made to judge
 */
public record ProviderStatus(String name, String circuitState, float failureRate,
                             int recentCalls, int recentFailures) {
}
