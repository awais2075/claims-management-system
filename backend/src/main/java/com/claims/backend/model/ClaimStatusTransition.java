package com.claims.backend.model;

import com.claims.backend.model.enums.NotificationEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * A move between sub-statuses the system allows (D6).
 *
 * <p>Table {@code claim_status_transitions}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "claim_status_transitions")
@IdClass(ClaimStatusTransitionId.class)
public class ClaimStatusTransition extends AuditableEntity {

    @Id
    @Column(updatable = false)
    private String fromSubStatus;

    @Id
    @Column(updatable = false)
    private String toSubStatus;

    /** A permission from the application.yml mapping (D25). Null when the claimant makes the move. */
    private String requiredPermission;

    /** The email to send, if any. */
    @Enumerated(EnumType.STRING)
    private NotificationEvent notificationEvent;

    @Column(nullable = false)
    private boolean requiresReason;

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

    public String getRequiredPermission() {
        return requiredPermission;
    }

    public void setRequiredPermission(String requiredPermission) {
        this.requiredPermission = requiredPermission;
    }

    public NotificationEvent getNotificationEvent() {
        return notificationEvent;
    }

    public void setNotificationEvent(NotificationEvent notificationEvent) {
        this.notificationEvent = notificationEvent;
    }

    public boolean isRequiresReason() {
        return requiresReason;
    }

    public void setRequiresReason(boolean requiresReason) {
        this.requiresReason = requiresReason;
    }
}
