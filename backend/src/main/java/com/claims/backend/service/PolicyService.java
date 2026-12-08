package com.claims.backend.service;

import com.claims.backend.dto.response.PolicyResponse;
import com.claims.backend.error.NotFoundException;
import com.claims.backend.repository.PolicyRepository;
import com.claims.backend.security.AccessService;
import com.claims.backend.security.Permissions;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Policies (D19): claimants see their own, to choose one when submitting a claim. */
@Service
@Transactional(readOnly = true)
public class PolicyService {

    private final AccessService access;
    private final PolicyRepository policies;
    private final ClaimViews views;

    public PolicyService(AccessService access, PolicyRepository policies, ClaimViews views) {
        this.access = access;
        this.policies = policies;
        this.views = views;
    }

    public List<PolicyResponse> mine() {
        var actor = access.current();
        if (!actor.isClaimant()) {
            throw new AccessDeniedException("Claimants only");
        }
        return policies.findByPolicyholderIdOrderByStartDateDesc(actor.id()).stream().map(views::policy).toList();
    }

    /** A claimant's own policy, or for staff any policy in a market where they can view claims. */
    public PolicyResponse get(UUID policyId) {
        var actor = access.current();
        return policies.findById(policyId)
            .filter(p -> actor.isClaimant() ? p.getPolicyholderId().equals(actor.id())
                : actor.can(Permissions.CLAIM_VIEW, p.getMarketCode()))
            .map(views::policy)
            .orElseThrow(() -> new NotFoundException("Policy not found: " + policyId));
    }
}
