package com.claims.backend.model;

import java.io.Serializable;

/** Composite primary key of {@link RolePermission}. */
public record RolePermissionId(String roleCode, String permissionCode) implements Serializable {
}
