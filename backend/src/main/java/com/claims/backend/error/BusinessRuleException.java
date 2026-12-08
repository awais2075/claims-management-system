package com.claims.backend.error;

/**
 * The request is well-formed but breaks a business rule, e.g. a claim on a lapsed
 * policy. Returns 422 with a stable {@code code} the frontend can react to.
 */
public class BusinessRuleException extends RuntimeException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
