package com.claims.backend.model;

import java.io.Serializable;

/** Composite primary key of {@link ClaimNumberSequence}. */
public record ClaimNumberSequenceId(String marketCode, String claimType, short year) implements Serializable {
}
