package com.claims.backend.controller;

import com.claims.backend.dto.response.PolicyResponse;
import com.claims.backend.service.PolicyService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/policies")
public class PolicyController {

    private final PolicyService policies;

    public PolicyController(PolicyService policies) {
        this.policies = policies;
    }

    /** Claimants: your policies, each with the vehicle or property it covers. */
    @GetMapping
    public List<PolicyResponse> mine() {
        return policies.mine();
    }

    @GetMapping("/{id}")
    public PolicyResponse get(@PathVariable UUID id) {
        return policies.get(id);
    }
}
