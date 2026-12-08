package com.claims.backend.controller;

import com.claims.backend.dto.response.DashboardResponse;
import com.claims.backend.dto.response.ReferenceResponse;
import com.claims.backend.dto.response.StaffMemberResponse;
import com.claims.backend.service.ClaimQueryService;
import com.claims.backend.service.ReferenceService;
import com.claims.backend.service.StaffDirectoryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Data the frontend loads once or shows on its home screen. */
@RestController
@RequestMapping("/api")
public class ReferenceController {

    private final ReferenceService reference;
    private final ClaimQueryService queries;
    private final StaffDirectoryService staffDirectory;

    public ReferenceController(ReferenceService reference, ClaimQueryService queries, StaffDirectoryService staffDirectory) {
        this.reference = reference;
        this.queries = queries;
        this.staffDirectory = staffDirectory;
    }

    /** Markets, claim types and loss causes, statuses, document types; plus sub-statuses and roles for staff. */
    @GetMapping("/reference")
    public ReferenceResponse reference() {
        return reference.get();
    }

    /** Counts for the home screen. */
    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return queries.dashboard();
    }

    /** Staff holding a role in a market, with their workload: whom a supervisor can reassign to. */
    @GetMapping("/staff")
    public List<StaffMemberResponse> staff(@RequestParam String market, @RequestParam String role) {
        return staffDirectory.list(market, role);
    }
}
