package com.claims.backend.controller;

import com.claims.backend.dto.request.RoleGrantsRequest;
import com.claims.backend.dto.request.UserStatusRequest;
import com.claims.backend.dto.response.PageResponse;
import com.claims.backend.dto.response.UserResponse;
import com.claims.backend.service.AdminUserService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** User management for admins (USER_MANAGE), in the markets they manage. */
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService admin;

    public AdminUserController(AdminUserService admin) {
        this.admin = admin;
    }

    @GetMapping
    public PageResponse<UserResponse> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String market,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return admin.list(type, status, market, q, page, size);
    }

    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return admin.get(id);
    }

    /** ACTIVE, INACTIVE or LOCKED, with a reason. */
    @PutMapping("/{id}/status")
    public UserResponse setStatus(@PathVariable UUID id, @Valid @RequestBody UserStatusRequest request) {
        return admin.setStatus(id, request);
    }

    /** The staff member's full set of roles in the markets you manage. */
    @PutMapping("/{id}/roles")
    public UserResponse setRoles(@PathVariable UUID id, @Valid @RequestBody RoleGrantsRequest request) {
        return admin.setRoles(id, request);
    }
}
