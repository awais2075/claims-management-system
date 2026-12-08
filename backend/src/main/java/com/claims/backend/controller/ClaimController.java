package com.claims.backend.controller;

import com.claims.backend.dto.request.CreateClaimRequest;
import com.claims.backend.dto.response.ActionResponse;
import com.claims.backend.dto.response.AssignmentResponse;
import com.claims.backend.dto.response.ClaimDetailResponse;
import com.claims.backend.dto.response.ClaimListItemResponse;
import com.claims.backend.dto.response.ClaimResponse;
import com.claims.backend.dto.response.EventResponse;
import com.claims.backend.dto.response.PageResponse;
import com.claims.backend.dto.response.TimelineEntryResponse;
import com.claims.backend.service.ClaimQueryService;
import com.claims.backend.service.ClaimService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/claims")
public class ClaimController {

    private final ClaimService claimService;
    private final ClaimQueryService queries;

    public ClaimController(ClaimService claimService, ClaimQueryService queries) {
        this.claimService = claimService;
        this.queries = queries;
    }

    /**
     * Claimants: their own claims. Staff: claims in their markets, filtered by status,
     * sub-status, market, claim type, assignment (MINE, UNASSIGNED) and claim number (q).
     * {@code state=OPEN} or {@code CLOSED}. Newest first, or {@code sort=oldest} for first-come-first-served queues.
     */
    @GetMapping
    public PageResponse<ClaimListItemResponse> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String subStatus,
            @RequestParam(required = false) String market,
            @RequestParam(required = false) String claimType,
            @RequestParam(required = false) String assignment,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "newest") String sort,
            @RequestParam(required = false) String state,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queries.list(new ClaimQueryService.ClaimFilter(status, subStatus, market, claimType, assignment, q, sort, state),
            page, size);
    }

    @GetMapping("/{id}")
    public ClaimDetailResponse get(@PathVariable UUID id) {
        return queries.get(id);
    }

    /** The claimant's view of the claim's history. */
    @GetMapping("/{id}/timeline")
    public List<TimelineEntryResponse> timeline(@PathVariable UUID id) {
        return queries.timeline(id);
    }

    /** The full trail, for staff (D7). */
    @GetMapping("/{id}/events")
    public List<EventResponse> events(@PathVariable UUID id) {
        return queries.events(id);
    }

    /** Everyone who has worked on the claim, and when. Staff only. */
    @GetMapping("/{id}/assignments")
    public List<AssignmentResponse> assignments(@PathVariable UUID id) {
        return queries.assignments(id);
    }

    /** What you can do to the claim now, to show only the buttons that will work. */
    @GetMapping("/{id}/actions")
    public List<ActionResponse> actions(@PathVariable UUID id) {
        return queries.actions(id);
    }

    /** A claimant submits a new claim on one of their own policies. */
    @PostMapping
    @PreAuthorize("hasRole('CLAIMANT')")
    public ResponseEntity<ClaimResponse> create(@Valid @RequestBody CreateClaimRequest request) {
        var claim = claimService.create(request);
        return ResponseEntity.created(URI.create("/api/claims/" + claim.id())).body(claim);
    }
}
