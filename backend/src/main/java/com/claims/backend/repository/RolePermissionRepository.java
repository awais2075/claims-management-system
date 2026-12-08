package com.claims.backend.repository;

import com.claims.backend.model.RolePermission;
import com.claims.backend.model.RolePermissionId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermission, RolePermissionId> {
}
