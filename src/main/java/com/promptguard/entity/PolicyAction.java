package com.promptguard.entity;

/**
 * What the gateway does when it finds a certain kind of sensitive data.
 * The order matters: later values are "stricter" (used in Phase 2 to pick
 * the strictest action when a prompt contains several kinds of data).
 */
public enum PolicyAction {
    /** Send the prompt unchanged. */
    ALLOW,
    /** Replace the sensitive value with a token like {@code <EMAIL_1>} before sending. */
    MASK,
    /** Refuse to send the prompt at all. */
    BLOCK
}
