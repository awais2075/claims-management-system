package com.claims.backend.controller;

import com.claims.backend.dto.request.ApprovalRequest;
import com.claims.backend.dto.request.DocumentRequestRequest;
import com.claims.backend.dto.request.PickUpRequest;
import com.claims.backend.dto.request.ReassignRequest;
import com.claims.backend.dto.request.ReleaseRequest;
import com.claims.backend.dto.request.TransitionRequest;
import com.claims.backend.dto.request.WithdrawalRequest;
import com.claims.backend.dto.response.ClaimDetailResponse;
import com.claims.backend.service.ClaimWorkflowService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Actions that move a claim along. Each returns the claim as it now stands. */
@RestController
@RequestMapping("/api/claims/{id}")
public class ClaimWorkflowController {

    private final ClaimWorkflowService workflow;

    public ClaimWorkflowController(ClaimWorkflowService workflow) {
        this.workflow = workflow;
    }

    /** Staff take the claim from the queue. Body optional: {"role": "SURVEYOR"}. */
    @PostMapping("/pick-up")
    public ClaimDetailResponse pickUp(@PathVariable UUID id, @RequestBody(required = false) PickUpRequest request) {
        return workflow.pickUp(id, request);
    }

    /** Give your part of the claim back to the queue. */
    @PostMapping("/release")
    public ClaimDetailResponse release(@PathVariable UUID id, @Valid @RequestBody(required = false) ReleaseRequest request) {
        return workflow.release(id, request);
    }

    /** Supervisors: hand a role's work on the claim to someone else, with a reason. */
    @PostMapping("/reassignment")
    public ClaimDetailResponse reassign(@PathVariable UUID id, @Valid @RequestBody ReassignRequest request) {
        return workflow.reassign(id, request);
    }

    /** Move to another sub-status, e.g. PENDING_APPROVAL, or reject (NOT_COVERED etc., with a reason). */
    @PostMapping("/transitions")
    public ClaimDetailResponse transition(@PathVariable UUID id, @Valid @RequestBody TransitionRequest request) {
        return workflow.transition(id, request);
    }

    /** Ask the claimant for documents; they get an email and see the request on their claim. */
    @PostMapping("/document-requests")
    public ClaimDetailResponse requestDocuments(@PathVariable UUID id, @Valid @RequestBody DocumentRequestRequest request) {
        return workflow.requestDocuments(id, request);
    }

    /** Approve and settle, within your approval limit. Above it: 422 OVER_APPROVAL_LIMIT, recorded in the trail. */
    @PostMapping("/approval")
    public ClaimDetailResponse approve(@PathVariable UUID id, @Valid @RequestBody ApprovalRequest request) {
        var outcome = workflow.approve(id, request);
        if (outcome.refusal() != null) {
            // Thrown after the service's transaction has committed, so the refusal stays in the trail.
            throw outcome.refusal();
        }
        return outcome.claim();
    }

    /** Claimants: withdraw your own open claim. */
    @PostMapping("/withdrawal")
    public ClaimDetailResponse withdraw(@PathVariable UUID id, @Valid @RequestBody(required = false) WithdrawalRequest request) {
        return workflow.withdraw(id, request);
    }
}
