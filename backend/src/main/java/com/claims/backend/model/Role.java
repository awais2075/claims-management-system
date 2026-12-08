package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A staff role: REVIEWER, SURVEYOR, SUPERVISOR or ADMIN (D2). Claimants have none.
 *
 * <p>Table {@code roles}.
 */
@Entity
@Table(name = "roles")
public class Role extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
