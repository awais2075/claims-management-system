package com.claims.backend.model;

import java.io.Serializable;
import java.util.UUID;

/** Composite primary key of {@link StaffMarketRole}. */
public record StaffMarketRoleId(UUID userId, String marketCode, String roleCode) implements Serializable {
}
