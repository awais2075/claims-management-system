package com.claims.backend.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * The one vehicle a MOTOR policy covers.
 *
 * <p>Table {@code policy_motor_vehicles}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "policy_motor_vehicles")
public class PolicyMotorVehicle extends AuditableEntity {

    /** Same id as the policy. */
    @Id
    @Column(updatable = false)
    private UUID policyId;

    @Column(nullable = false, updatable = false)
    private String claimType = "MOTOR";

    @Column(nullable = false)
    private String registrationNo;

    @Column(nullable = false)
    private String make;

    @Column(nullable = false)
    private String model;

    @Column(nullable = false)
    private short year;

    private String chassisNo;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public String getClaimType() {
        return claimType;
    }

    public String getRegistrationNo() {
        return registrationNo;
    }

    public void setRegistrationNo(String registrationNo) {
        this.registrationNo = registrationNo;
    }

    public String getMake() {
        return make;
    }

    public void setMake(String make) {
        this.make = make;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public short getYear() {
        return year;
    }

    public void setYear(short year) {
        this.year = year;
    }

    public String getChassisNo() {
        return chassisNo;
    }

    public void setChassisNo(String chassisNo) {
        this.chassisNo = chassisNo;
    }
}
