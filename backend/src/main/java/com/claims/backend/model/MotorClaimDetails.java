package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * What happened in a motor incident. The vehicle comes from the policy.
 *
 * <p>Table {@code motor_claim_details}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "motor_claim_details")
public class MotorClaimDetails extends AuditableEntity implements Persistable<UUID> {

    /** Same id as the claim. */
    @Id
    @Column(updatable = false)
    private UUID claimId;

    @Column(nullable = false, updatable = false)
    private String claimType = "MOTOR";

    @Column(nullable = false)
    private String driverName;

    private String driverLicenseNo;

    @Column(nullable = false)
    private boolean driverIsPolicyholder;

    @Column(nullable = false)
    private boolean thirdPartyInvolved;

    private String thirdPartyDetails;

    private String policeReportNo;

    private String preferredWorkshop;

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public String getClaimType() {
        return claimType;
    }

    public String getDriverName() {
        return driverName;
    }

    public void setDriverName(String driverName) {
        this.driverName = driverName;
    }

    public String getDriverLicenseNo() {
        return driverLicenseNo;
    }

    public void setDriverLicenseNo(String driverLicenseNo) {
        this.driverLicenseNo = driverLicenseNo;
    }

    public boolean isDriverIsPolicyholder() {
        return driverIsPolicyholder;
    }

    public void setDriverIsPolicyholder(boolean driverIsPolicyholder) {
        this.driverIsPolicyholder = driverIsPolicyholder;
    }

    public boolean isThirdPartyInvolved() {
        return thirdPartyInvolved;
    }

    public void setThirdPartyInvolved(boolean thirdPartyInvolved) {
        this.thirdPartyInvolved = thirdPartyInvolved;
    }

    public String getThirdPartyDetails() {
        return thirdPartyDetails;
    }

    public void setThirdPartyDetails(String thirdPartyDetails) {
        this.thirdPartyDetails = thirdPartyDetails;
    }

    public String getPoliceReportNo() {
        return policeReportNo;
    }

    public void setPoliceReportNo(String policeReportNo) {
        this.policeReportNo = policeReportNo;
    }

    public String getPreferredWorkshop() {
        return preferredWorkshop;
    }

    public void setPreferredWorkshop(String preferredWorkshop) {
        this.preferredWorkshop = preferredWorkshop;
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
