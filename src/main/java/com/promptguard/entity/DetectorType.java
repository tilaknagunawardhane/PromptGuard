package com.promptguard.entity;

/**
 * The kinds of sensitive data PromptGuard can find in a prompt.
 * Each value will get its own Detector class in Phase 1.
 */
public enum DetectorType {
    EMAIL,
    PHONE,
    CREDIT_CARD,
    API_KEY,
    NATIONAL_ID,
    /** Company-specific words, e.g. secret project names. */
    CUSTOM_KEYWORD,
    /** Attempts to override the AI's instructions ("ignore previous instructions..."). Added in Phase 5. */
    PROMPT_INJECTION
}
