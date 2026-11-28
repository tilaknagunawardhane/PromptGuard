package com.promptguard.exception;

/**
 * The request is well-formed JSON but breaks a business rule → HTTP 400.
 * Example: "an EMPLOYEE must belong to a team".
 *
 * <p>Difference from validation annotations: {@code @NotBlank} checks ONE field on its own.
 * Rules that combine fields or need the database belong in the service and throw this.
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
