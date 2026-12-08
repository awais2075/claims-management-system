package com.claims.backend.repository;

import com.claims.backend.model.ClaimSubStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimSubStatusRepository extends JpaRepository<ClaimSubStatus, String> {

    List<ClaimSubStatus> findByTerminalFalse();
}
