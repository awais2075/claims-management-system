package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * A claim and its current state (D7). History lives in ClaimEvent and ClaimAssignment.
 *
 * <p>Table {@code claims}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claims")
public class Claim extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    /** e.g. SG-MOT-2026-000123. */
    @Column(nullable = false, unique = true)
    private String claimNumber;

    /** Must be one of the claimant's own policies. */
    @Column(nullable = false)
    private UUID policyId;

    @Column(nullable = false)
    private UUID claimantId;

    /** Copied from the policy. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, columnDefinition = "char(2)")
    private String marketCode;

    /** Copied from the policy. */
    @Column(nullable = false)
    private String claimType;

    /** One of the configured loss causes for the claim type (D23). */
    @Column(nullable = false)
    private String lossCause;

    @Column(nullable = false)
    private Instant incidentAt;

    @Column(nullable = false)
    private String incidentLocation;

    @Column(nullable = false)
    private String description;

    @Column(precision = 18, scale = 2)
    private BigDecimal claimedAmount;

    @Column(precision = 18, scale = 2)
    private BigDecimal approvedAmount;

    private UUID approvedBy;

    private Instant approvedAt;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, columnDefinition = "char(3)")
    private String currencyCode;

    /** What the claimant sees (D5). */
    @Column(nullable = false)
    private String statusCode;

    /** The internal step (D5). */
    @Column(nullable = false)
    private String subStatusCode;

    private Instant closedAt;

    /** Optimistic locking (D13). */
    @Version
    @Column(nullable = false)
    private int version;

    public UUID getId() {
        return id;
    }

    public String getClaimNumber() {
        return claimNumber;
    }

    public void setClaimNumber(String claimNumber) {
        this.claimNumber = claimNumber;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getClaimantId() {
        return claimantId;
    }

    public void setClaimantId(UUID claimantId) {
        this.claimantId = claimantId;
    }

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

    public String getLossCause() {
        return lossCause;
    }

    public void setLossCause(String lossCause) {
        this.lossCause = lossCause;
    }

    public Instant getIncidentAt() {
        return incidentAt;
    }

    public void setIncidentAt(Instant incidentAt) {
        this.incidentAt = incidentAt;
    }

    public String getIncidentLocation() {
        return incidentLocation;
    }

    public void setIncidentLocation(String incidentLocation) {
        this.incidentLocation = incidentLocation;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getClaimedAmount() {
        return claimedAmount;
    }

    public void setClaimedAmount(BigDecimal claimedAmount) {
        this.claimedAmount = claimedAmount;
    }

    public BigDecimal getApprovedAmount() {
        return approvedAmount;
    }

    public void setApprovedAmount(BigDecimal approvedAmount) {
        this.approvedAmount = approvedAmount;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(UUID approvedBy) {
        this.approvedBy = approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public void setCurrencyCode(String currencyCode) {
        this.currencyCode = currencyCode;
    }

    public String getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(String statusCode) {
        this.statusCode = statusCode;
    }

    public String getSubStatusCode() {
        return subStatusCode;
    }

    public void setSubStatusCode(String subStatusCode) {
        this.subStatusCode = subStatusCode;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(Instant closedAt) {
        this.closedAt = closedAt;
    }

    public int getVersion() {
        return version;
    }
}
