package com.claims.backend.model;

import com.claims.backend.model.enums.ClaimEventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

/**
 * One entry in the append-only claim trail (D7). Hibernate never updates it.
 *
 * <p>Table {@code claim_events}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_events")
@Immutable
public class ClaimEvent extends AuditableEntity {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(nullable = false)
    private UUID claimId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ClaimEventType eventType;

    private String fromSubStatus;

    private String toSubStatus;

    private UUID fromAssigneeId;

    private UUID toAssigneeId;

    private String reason;

    /** Anything else, as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String details;

    @Column(nullable = false)
    private boolean visibleToClaimant;

    public UUID getId() {
        return id;
    }

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public ClaimEventType getEventType() {
        return eventType;
    }

    public void setEventType(ClaimEventType eventType) {
        this.eventType = eventType;
    }

    public String getFromSubStatus() {
        return fromSubStatus;
    }

    public void setFromSubStatus(String fromSubStatus) {
        this.fromSubStatus = fromSubStatus;
    }

    public String getToSubStatus() {
        return toSubStatus;
    }

    public void setToSubStatus(String toSubStatus) {
        this.toSubStatus = toSubStatus;
    }

    public UUID getFromAssigneeId() {
        return fromAssigneeId;
    }

    public void setFromAssigneeId(UUID fromAssigneeId) {
        this.fromAssigneeId = fromAssigneeId;
    }

    public UUID getToAssigneeId() {
        return toAssigneeId;
    }

    public void setToAssigneeId(UUID toAssigneeId) {
        this.toAssigneeId = toAssigneeId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    public boolean isVisibleToClaimant() {
        return visibleToClaimant;
    }

    public void setVisibleToClaimant(boolean visibleToClaimant) {
        this.visibleToClaimant = visibleToClaimant;
    }
}
