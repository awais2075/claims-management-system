package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Grants a permission to a role (D3).
 *
 * <p>Table {@code role_permissions}. Related rows are referenced by code only, with no JPA associations.
 */
@Entity
@Table(name = "role_permissions")
@IdClass(RolePermissionId.class)
public class RolePermission extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String roleCode;

    @Id
    @Column(updatable = false)
    private String permissionCode;

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public void setPermissionCode(String permissionCode) {
        this.permissionCode = permissionCode;
    }
}
