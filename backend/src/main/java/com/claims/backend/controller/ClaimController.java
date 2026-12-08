package com.claims.backend.controller;

import com.claims.backend.dto.request.CreateClaimRequest;
import com.claims.backend.dto.response.ClaimResponse;
import com.claims.backend.service.ClaimService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/claims")
public class ClaimController {

    private final ClaimService claimService;

    public ClaimController(ClaimService claimService) {
        this.claimService = claimService;
    }

    /** A claimant submits a new claim on one of their own policies. */
    @PostMapping
    @PreAuthorize("hasRole('CLAIMANT')")
    public ResponseEntity<ClaimResponse> create(@Valid @RequestBody CreateClaimRequest request) {
        var claim = claimService.create(request);
        return ResponseEntity.created(URI.create("/api/claims/" + claim.id())).body(claim);
    }
}
