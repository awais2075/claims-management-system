package com.claims.backend.security;

/** Permission codes from the {@code permissions} table (D3). Code checks these, never role names. */
public final class Permissions {

    public static final String CLAIM_VIEW = "CLAIM_VIEW";
    public static final String CLAIM_PICK_UP = "CLAIM_PICK_UP";
    public static final String CLAIM_RELEASE = "CLAIM_RELEASE";
    public static final String CLAIM_REASSIGN = "CLAIM_REASSIGN";
    public static final String CLAIM_REQUEST_DOCUMENTS = "CLAIM_REQUEST_DOCUMENTS";
    public static final String SURVEY_RECORD = "SURVEY_RECORD";
    public static final String CLAIM_APPROVE = "CLAIM_APPROVE";
    public static final String CLAIM_REJECT = "CLAIM_REJECT";
    public static final String USER_MANAGE = "USER_MANAGE";
    public static final String APPROVAL_LIMIT_MANAGE = "APPROVAL_LIMIT_MANAGE";

    private Permissions() {
    }
}
