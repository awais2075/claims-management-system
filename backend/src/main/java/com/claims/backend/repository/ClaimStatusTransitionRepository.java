package com.claims.backend.repository;

import com.claims.backend.model.ClaimStatusTransition;
import com.claims.backend.model.ClaimStatusTransitionId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimStatusTransitionRepository extends JpaRepository<ClaimStatusTransition, ClaimStatusTransitionId> {

    List<ClaimStatusTransition> findByFromSubStatus(String fromSubStatus);
}
