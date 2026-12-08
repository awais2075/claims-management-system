package com.claims.backend.repository;

import com.claims.backend.model.PropertyClaimDetails;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PropertyClaimDetailsRepository extends JpaRepository<PropertyClaimDetails, UUID> {
}
