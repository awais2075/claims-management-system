package com.claims.backend.repository;

import com.claims.backend.model.StaffMarketRole;
import com.claims.backend.model.StaffMarketRoleId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffMarketRoleRepository extends JpaRepository<StaffMarketRole, StaffMarketRoleId> {

    List<StaffMarketRole> findByUserId(UUID userId);

    List<StaffMarketRole> findByMarketCodeAndRoleCode(String marketCode, String roleCode);
}
