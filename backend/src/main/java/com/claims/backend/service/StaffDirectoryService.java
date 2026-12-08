package com.claims.backend.service;

import com.claims.backend.dto.response.StaffMemberResponse;
import com.claims.backend.error.BusinessRuleException;
import com.claims.backend.model.StaffMarketRole;
import com.claims.backend.model.User;
import com.claims.backend.model.enums.UserStatus;
import com.claims.backend.repository.ClaimAssignmentRepository;
import com.claims.backend.repository.StaffMarketRoleRepository;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Permissions;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Who holds a role in a market, with their current workload: the list a supervisor reassigns from. */
@Service
@Transactional(readOnly = true)
public class StaffDirectoryService {

    private final AccessService access;
    private final StaffMarketRoleRepository staffRoles;
    private final UserRepository users;
    private final ClaimAssignmentRepository assignments;

    public StaffDirectoryService(AccessService access, StaffMarketRoleRepository staffRoles, UserRepository users,
                                 ClaimAssignmentRepository assignments) {
        this.access = access;
        this.staffRoles = staffRoles;
        this.users = users;
        this.assignments = assignments;
    }

    public List<StaffMemberResponse> list(String market, String role) {
        if (market == null || market.isBlank() || role == null || role.isBlank()) {
            throw new BusinessRuleException("FILTER_REQUIRED", "Give both market and role.");
        }
        var marketCode = market.trim().toUpperCase();
        var roleCode = role.trim().toUpperCase();
        var actor = access.current();
        if (!actor.can(Permissions.CLAIM_REASSIGN, marketCode) && !actor.can(Permissions.USER_MANAGE, marketCode)) {
            throw new AccessDeniedException("You can't list staff in " + marketCode);
        }
        var ids = staffRoles.findByMarketCodeAndRoleCode(marketCode, roleCode).stream().map(StaffMarketRole::getUserId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        var workload = new HashMap<java.util.UUID, Long>();
        assignments.countActiveByAssignee(ids).forEach(w -> workload.put(w.getUserId(), w.getTotal()));
        return users.findAllById(ids).stream()
            .filter(u -> u.getStatus() == UserStatus.ACTIVE)
            .sorted(Comparator.comparing(User::getFullName))
            .map(u -> new StaffMemberResponse(u.getId(), u.getFullName(), u.getEmail(), u.getEmployeeCode(),
                workload.getOrDefault(u.getId(), 0L)))
            .toList();
    }
}
