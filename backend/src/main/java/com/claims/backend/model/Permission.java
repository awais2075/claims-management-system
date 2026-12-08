package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Something a role may do, such as CLAIM_REASSIGN (D3). Code checks permissions, never role names.
 *
 * <p>Table {@code permissions}.
 */
@Entity
@Table(name = "permissions")
public class Permission extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String code;

    @Column(nullable = false)
    private String description;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
