package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The most a staff role can approve in one market, in that market's currency (D28).
 * A role with no row for a market can't approve there.
 *
 * <p>Table {@code approval_limits}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "approval_limits")
@IdClass(ApprovalLimitId.class)
public class ApprovalLimit extends AuditableEntity {

    /** A staff role code such as REVIEWER (D2). */
    @Id
    @Column(updatable = false)
    private String roleCode;

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(updatable = false, columnDefinition = "char(2)")
    private String marketCode;

    /** Always the market's currency (enforced by a foreign key). */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, columnDefinition = "char(3)")
    private String currencyCode;

    /** Null means no upper limit. */
    @Column(precision = 18, scale = 2)
    private BigDecimal maxAmount;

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

    public BigDecimal getMaxAmount() {
        return maxAmount;
    }

    public void setMaxAmount(BigDecimal maxAmount) {
        this.maxAmount = maxAmount;
    }
}
