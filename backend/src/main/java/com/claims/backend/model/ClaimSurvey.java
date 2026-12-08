package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A surveyor visit for a claim.
 *
 * <p>Table {@code claim_surveys}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_surveys")
public class ClaimSurvey extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false)
    private UUID claimId;

    @Column(nullable = false)
    private UUID surveyorId;

    private Instant scheduledAt;

    private String location;

    private Instant completedAt;

    private String findings;

    @Column(precision = 18, scale = 2)
    private BigDecimal assessedAmount;

    private UUID reportDocumentId;

    public UUID getId() {
        return id;
    }

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public UUID getSurveyorId() {
        return surveyorId;
    }

    public void setSurveyorId(UUID surveyorId) {
        this.surveyorId = surveyorId;
    }

    public Instant getScheduledAt() {
        return scheduledAt;
    }

    public void setScheduledAt(Instant scheduledAt) {
        this.scheduledAt = scheduledAt;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public String getFindings() {
        return findings;
    }

    public void setFindings(String findings) {
        this.findings = findings;
    }

    public BigDecimal getAssessedAmount() {
        return assessedAmount;
    }

    public void setAssessedAmount(BigDecimal assessedAmount) {
        this.assessedAmount = assessedAmount;
    }

    public UUID getReportDocumentId() {
        return reportDocumentId;
    }

    public void setReportDocumentId(UUID reportDocumentId) {
        this.reportDocumentId = reportDocumentId;
    }
}
