package com.claims.backend.error;

/** Wrong email or password, or an account that can't sign in. Returns 401 with one message for all cases. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password.");
    }
}
