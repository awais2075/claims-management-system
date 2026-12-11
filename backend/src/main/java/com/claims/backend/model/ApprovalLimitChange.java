package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * One change to an approval limit (D29), written once and never updated. Who made it is
 * createdBy, and when is createdAt.
 *
 * <p>Table {@code approval_limit_changes}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "approval_limit_changes")
public class ApprovalLimitChange extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private String roleCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, columnDefinition = "char(2)")
    private String marketCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, columnDefinition = "char(3)")
    private String currencyCode;

    /** Null: there was no limit, or no row for the role in the market. */
    @Column(precision = 18, scale = 2, updatable = false)
    private BigDecimal oldMaxAmount;

    @Column(nullable = false, precision = 18, scale = 2, updatable = false)
    private BigDecimal newMaxAmount;

    @Column(nullable = false, updatable = false)
    private String reason;

    public UUID getId() {
        return id;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }

    public String getMarketCode() {
        return marketCode;
    }

    public void setMarketCode(String marketCode) {
        this.marketCode = marketCode;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }

    public BigDecimal getOldMaxAmount() {
        return oldMaxAmount;
    }

    public void setOldMaxAmount(BigDecimal oldMaxAmount) {
        this.oldMaxAmount = oldMaxAmount;
    }

    public BigDecimal getNewMaxAmount() {
        return newMaxAmount;
    }

    public void setNewMaxAmount(BigDecimal newMaxAmount) {
        this.newMaxAmount = newMaxAmount;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
