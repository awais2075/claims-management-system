package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A policy with the one vehicle or property it covers. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PolicyResponse(
        UUID id,
        String policyNumber,
        String claimType,
        String marketCode,
        String status,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal sumInsured,
        BigDecimal deductible,
        String currencyCode,
        Vehicle vehicle,
        Property property) {

    public record Vehicle(String registrationNo, String make, String model, short year) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Property(String propertyType, String addressLine1, String addressLine2, String city,
                           String stateProvince, String postalCode, String ownership) {
    }
}
