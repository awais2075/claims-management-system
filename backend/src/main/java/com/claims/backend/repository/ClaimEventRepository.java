package com.claims.backend.repository;

import com.claims.backend.model.ClaimEvent;
import com.claims.backend.model.enums.ClaimEventType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {

    List<ClaimEvent> findByClaimIdOrderByCreatedAtAscIdAsc(UUID claimId);

    List<ClaimEvent> findByClaimIdAndVisibleToClaimantTrueOrderByCreatedAtAscIdAsc(UUID claimId);

    Optional<ClaimEvent> findFirstByClaimIdAndEventTypeOrderByCreatedAtDescIdDesc(UUID claimId, ClaimEventType eventType);
}
