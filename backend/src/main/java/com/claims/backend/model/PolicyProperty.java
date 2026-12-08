package com.claims.backend.model;

import com.claims.backend.model.enums.PropertyOwnership;
import com.claims.backend.model.enums.PropertyType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * The one property a PROPERTY policy covers.
 *
 * <p>Table {@code policy_properties}. Related rows are referenced by id only, with no JPA associations.
 */
@Entity
@Table(name = "policy_properties")
public class PolicyProperty extends AuditableEntity {

    /** Same id as the policy. */
    @Id
    @Column(updatable = false)
    private UUID policyId;

    @Column(nullable = false, updatable = false)
    private String claimType = "PROPERTY";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PropertyType propertyType;

    @Column(nullable = false)
    private String addressLine1;

    private String addressLine2;

    @Column(nullable = false)
    private String city;

    private String stateProvince;

    @Column(nullable = false)
    private String postalCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PropertyOwnership ownership;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public String getClaimType() {
        return claimType;
    }

    public PropertyType getPropertyType() {
        return propertyType;
    }

    public void setPropertyType(PropertyType propertyType) {
        this.propertyType = propertyType;
    }

    public String getAddressLine1() {
        return addressLine1;
    }

    public void setAddressLine1(String addressLine1) {
        this.addressLine1 = addressLine1;
    }

    public String getAddressLine2() {
        return addressLine2;
    }

    public void setAddressLine2(String addressLine2) {
        this.addressLine2 = addressLine2;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getStateProvince() {
        return stateProvince;
    }

    public void setStateProvince(String stateProvince) {
        this.stateProvince = stateProvince;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public PropertyOwnership getOwnership() {
        return ownership;
    }

    public void setOwnership(PropertyOwnership ownership) {
        this.ownership = ownership;
    }
}
