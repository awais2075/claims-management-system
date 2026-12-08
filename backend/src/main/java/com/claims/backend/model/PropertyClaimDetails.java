package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * What happened in a property incident. The property comes from the policy.
 *
 * <p>Table {@code property_claim_details}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "property_claim_details")
public class PropertyClaimDetails extends AuditableEntity implements Persistable<UUID> {

    /** Same id as the claim. */
    @Id
    @Column(updatable = false)
    private UUID claimId;

    @Column(nullable = false, updatable = false)
    private String claimType = "PROPERTY";

    @Column(nullable = false)
    private String damagedItems;

    @Column(name = "is_habitable")
    private Boolean habitable;

    @Column(nullable = false)
    private boolean emergencyRepairsDone;

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public String getClaimType() {
        return claimType;
    }

    public String getDamagedItems() {
        return damagedItems;
    }

    public void setDamagedItems(String damagedItems) {
        this.damagedItems = damagedItems;
    }

    public Boolean getHabitable() {
        return habitable;
    }

    public void setHabitable(Boolean habitable) {
        this.habitable = habitable;
    }

    public boolean isEmergencyRepairsDone() {
        return emergencyRepairsDone;
    }

    public void setEmergencyRepairsDone(boolean emergencyRepairsDone) {
        this.emergencyRepairsDone = emergencyRepairsDone;
    }

    @Override
    public UUID getId() {
        return claimId;
    }

    /**
     * The id is the claim's, set before saving, so Spring Data can't use a null id to spot
     * a new row. It's new until auditing has set createdAt, so save() inserts, not merges.
     */
    @Override
    public boolean isNew() {
        return getCreatedAt() == null;
    }
}
