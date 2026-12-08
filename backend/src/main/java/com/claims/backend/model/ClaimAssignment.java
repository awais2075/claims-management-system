package com.claims.backend.model;

import com.claims.backend.model.enums.AssignmentEndReason;
import com.claims.backend.model.enums.AssignmentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.UuidGenerator;

/**
 * A staff member working on a claim. Rows are never overwritten (D8).
 *
 * <p>Table {@code claim_assignments}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_assignments")
public class ClaimAssignment extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false)
    private UUID claimId;

    @Column(nullable = false)
    private UUID assigneeId;

    /** One active person per role on a claim. */
    @Column(nullable = false)
    private String assignmentRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AssignmentType assignmentType;

    /** Null while still active. */
    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    private AssignmentEndReason endReason;

    /** Required when reassigned. */
    private String note;

    public UUID getId() {
        return id;
    }

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public void setAssigneeId(UUID assigneeId) {
        this.assigneeId = assigneeId;
    }

    public String getAssignmentRole() {
        return assignmentRole;
    }

    public void setAssignmentRole(String assignmentRole) {
        this.assignmentRole = assignmentRole;
    }

    public AssignmentType getAssignmentType() {
        return assignmentType;
    }

    public void setAssignmentType(AssignmentType assignmentType) {
        this.assignmentType = assignmentType;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(Instant endedAt) {
        this.endedAt = endedAt;
    }

    public AssignmentEndReason getEndReason() {
        return endReason;
    }

    public void setEndReason(AssignmentEndReason endReason) {
        this.endReason = endReason;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
