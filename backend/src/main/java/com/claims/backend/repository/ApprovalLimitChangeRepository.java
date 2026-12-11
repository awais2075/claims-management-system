package com.claims.backend.repository;

import com.claims.backend.model.ApprovalLimitChange;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ApprovalLimitChangeRepository extends JpaRepository<ApprovalLimitChange, UUID> {

    /** Newest first. */
    List<ApprovalLimitChange> findTop50ByMarketCodeInOrderByCreatedAtDesc(Collection<String> marketCodes);
}
