package com.claims.backend.repository;

import com.claims.backend.model.Policy;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PolicyRepository extends JpaRepository<Policy, UUID> {

    List<Policy> findByPolicyholderIdOrderByStartDateDesc(UUID policyholderId);
}
