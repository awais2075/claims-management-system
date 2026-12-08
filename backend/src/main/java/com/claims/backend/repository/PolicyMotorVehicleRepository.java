package com.claims.backend.repository;

import com.claims.backend.model.PolicyMotorVehicle;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyMotorVehicleRepository extends JpaRepository<PolicyMotorVehicle, UUID> {
}
