package com.claims.backend.model;

import java.io.Serializable;

/** Composite primary key of {@link ClaimStatusTransition}. */
public record ClaimStatusTransitionId(String fromSubStatus, String toSubStatus) implements Serializable {
}
