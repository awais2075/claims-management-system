package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A status the claimant sees, such as ACTION_REQUIRED (D5, D6).
 *
 * <p>Table {@code claim_statuses}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_statuses")
public class ClaimStatus extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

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
}
