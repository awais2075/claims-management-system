package com.claims.backend.model;

import java.io.Serializable;

/** Composite primary key of {@link ApprovalLimit}. */
public record ApprovalLimitId(String roleCode, String marketCode) implements Serializable {
}
