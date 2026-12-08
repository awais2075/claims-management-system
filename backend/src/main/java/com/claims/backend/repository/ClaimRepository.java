package com.claims.backend.repository;

import com.claims.backend.model.Claim;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimRepository extends JpaRepository<Claim, UUID> {
}
