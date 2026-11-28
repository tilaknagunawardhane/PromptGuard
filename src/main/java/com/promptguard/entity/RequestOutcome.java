package com.promptguard.entity;

/** How a gateway request ended. Stored in {@code audit_logs.outcome}. */
public enum RequestOutcome {
    /** The AI answered and the user got a response. */
    COMPLETED,
    /** The policy blocked the prompt; the AI was never called. */
    BLOCKED,
    /** The AI provider failed (down, timeout, bad key...). */
    FAILED
}
