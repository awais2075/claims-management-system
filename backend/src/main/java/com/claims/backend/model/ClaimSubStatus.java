package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * An internal step, such as DOCUMENTS_REQUESTED, belonging to one status (D5, D6).
 *
 * <p>Table {@code claim_sub_statuses}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_sub_statuses")
public class ClaimSubStatus extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String code;

    @Column(nullable = false)
    private String statusCode;

    @Column(nullable = false)
    private String name;

    @Column(name = "is_terminal", nullable = false)
    private boolean terminal;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(String statusCode) {
        this.statusCode = statusCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isTerminal() {
        return terminal;
    }

    public void setTerminal(boolean terminal) {
        this.terminal = terminal;
    }
}
