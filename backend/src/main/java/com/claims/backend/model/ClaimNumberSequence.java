package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Last claim number issued per market, claim type and year.
 *
 * <p>Table {@code claim_number_sequences}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_number_sequences")
@IdClass(ClaimNumberSequenceId.class)
public class ClaimNumberSequence extends AuditableEntity {

    @Id
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(columnDefinition = "char(2)")
    private String marketCode;

    @Id
    @Column(updatable = false)
    private String claimType;

    @Id
    @Column(updatable = false)
    private short year;

    @Column(nullable = false)
    private int lastValue;

    public String getMarketCode() {
        return marketCode;
    }

    public void setMarketCode(String marketCode) {
        this.marketCode = marketCode;
    }

    public String getClaimType() {
        return claimType;
    }

    public void setClaimType(String claimType) {
        this.claimType = claimType;
    }

    public short getYear() {
        return year;
    }

    public void setYear(short year) {
        this.year = year;
    }

    public int getLastValue() {
        return lastValue;
    }

    public void setLastValue(int lastValue) {
        this.lastValue = lastValue;
    }
}
