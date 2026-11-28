package com.promptguard.exception;

/**
 * Thrown when creating something whose unique value is already taken
 * (team name, user email...) → HTTP 409 Conflict.
 */
public class DuplicateResourceException extends RuntimeException {

    public DuplicateResourceException(String message) {
        super(message);
    }
}
