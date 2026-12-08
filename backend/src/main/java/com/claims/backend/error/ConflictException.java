package com.claims.backend.error;

/**
 * The request clashes with the claim's current state, e.g. picking up a claim someone
 * else already holds. Returns 409 with a stable {@code code}.
 */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
