package com.claims.backend.controller;

import com.claims.backend.dto.request.ApprovalLimitRequest;
import com.claims.backend.dto.response.ApprovalLimitsResponse;
import com.claims.backend.service.ApprovalLimitService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Approval limits per role and market (D28, D29): staff read them, supervisors set reviewers'. */
@RestController
@RequestMapping("/api/approval-limits")
public class ApprovalLimitController {

    private final ApprovalLimitService approvalLimits;

    public ApprovalLimitController(ApprovalLimitService approvalLimits) {
        this.approvalLimits = approvalLimits;
    }

    /** The limits in the markets where you hold a role, your own limit, and the latest changes. Staff only. */
    @GetMapping
    public ApprovalLimitsResponse list() {
        return approvalLimits.list();
    }

    /**
     * Sets a role's limit in a market, in the market's currency, with a reason. Needs
     * APPROVAL_LIMIT_MANAGE there, only for roles ranked below yours, and never above your own limit.
     */
    @PutMapping("/{market}/{role}")
    public ApprovalLimitsResponse.Limit set(@PathVariable String market, @PathVariable String role,
                                            @Valid @RequestBody ApprovalLimitRequest request) {
        return approvalLimits.set(market, role, request);
    }
}
