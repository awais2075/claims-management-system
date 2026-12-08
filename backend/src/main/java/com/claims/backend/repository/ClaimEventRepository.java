package com.claims.backend.repository;

import com.claims.backend.model.ClaimEvent;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {
}
