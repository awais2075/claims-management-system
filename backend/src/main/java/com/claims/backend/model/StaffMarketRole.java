package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A staff member's role in one market (D2): a reviewer in SG and MY has two rows.
 *
 * <p>Table {@code staff_market_roles}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "staff_market_roles")
@IdClass(StaffMarketRoleId.class)
public class StaffMarketRole extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private UUID userId;

    /** Market code. */
    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(updatable = false, columnDefinition = "char(2)")
    private String marketCode;

    @Id
    @Column(updatable = false)
    private String roleCode;

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getMarketCode() {
        return marketCode;
    }

    public void setMarketCode(String marketCode) {
        this.marketCode = marketCode;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public void setRoleCode(String roleCode) {
        this.roleCode = roleCode;
    }
}
