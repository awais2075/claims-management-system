package com.claims.backend.repository;

import com.claims.backend.model.ApprovalLimit;
import com.claims.backend.model.ApprovalLimitId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalLimitRepository extends JpaRepository<ApprovalLimit, ApprovalLimitId> {
}
