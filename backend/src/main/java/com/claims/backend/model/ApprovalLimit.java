package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * The most a staff role can approve: a plain number, not tied to a market or currency (D16).
 *
 * <p>Table {@code approval_limits}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "approval_limits")
public class ApprovalLimit extends AuditableEntity {

    /** A staff role name such as REVIEWER, matching the Keycloak roles (D25). */
    @Id
    @Column(updatable = false)
    private String roleCode;

    /** Null means no upper limit. */
    @Column(precision = 18, scale = 2)
    private BigDecimal maxAmount;

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }

    public void setMaxAmount(BigDecimal maxAmount) {
        this.maxAmount = maxAmount;
    }
}
