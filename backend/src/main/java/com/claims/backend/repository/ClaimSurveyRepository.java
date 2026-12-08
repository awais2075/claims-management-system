package com.claims.backend.repository;

import com.claims.backend.model.ClaimSurvey;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimSurveyRepository extends JpaRepository<ClaimSurvey, UUID> {

    List<ClaimSurvey> findByClaimIdOrderByCreatedAtAsc(UUID claimId);
}
