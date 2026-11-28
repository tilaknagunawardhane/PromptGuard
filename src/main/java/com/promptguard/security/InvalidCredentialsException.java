package com.promptguard.security;

/**
 * Login failed → HTTP 401.
 *
 * <p>ONE message for every reason (unknown email, wrong password, no password set, deactivated).
 * Different messages would let an attacker find out which emails have accounts ("user enumeration").
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
