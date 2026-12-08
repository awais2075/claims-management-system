package com.claims.backend.model;

import java.util.UUID;

/** The built-in SYSTEM user (D21): author of seed data and automatic actions. It can't sign in. */
public final class SystemUser {

    public static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private SystemUser() {
    }
}
