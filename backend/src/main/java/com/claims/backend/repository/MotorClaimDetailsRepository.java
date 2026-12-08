package com.claims.backend.repository;

import com.claims.backend.model.MotorClaimDetails;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MotorClaimDetailsRepository extends JpaRepository<MotorClaimDetails, UUID> {
}
