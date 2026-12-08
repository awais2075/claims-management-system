package com.claims.backend.error;

/** Something the caller asked for doesn't exist, or isn't theirs to see. Returns 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
