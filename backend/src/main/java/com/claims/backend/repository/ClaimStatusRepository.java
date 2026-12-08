package com.claims.backend.repository;

import com.claims.backend.model.ClaimStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimStatusRepository extends JpaRepository<ClaimStatus, String> {
}
