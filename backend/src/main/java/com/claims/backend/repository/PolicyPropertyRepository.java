package com.claims.backend.repository;

import com.claims.backend.model.PolicyProperty;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyPropertyRepository extends JpaRepository<PolicyProperty, UUID> {
}
