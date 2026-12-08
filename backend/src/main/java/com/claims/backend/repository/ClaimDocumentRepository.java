package com.claims.backend.repository;

import com.claims.backend.model.ClaimDocument;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimDocumentRepository extends JpaRepository<ClaimDocument, UUID> {

    List<ClaimDocument> findByClaimIdOrderByCreatedAtAsc(UUID claimId);
}
