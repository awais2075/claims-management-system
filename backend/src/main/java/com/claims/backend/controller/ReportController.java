package com.claims.backend.controller;

import com.claims.backend.dto.response.TeamPerformanceResponse;
import com.claims.backend.service.TeamPerformanceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reports for supervisors. */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final TeamPerformanceService teamPerformance;

    public ReportController(TeamPerformanceService teamPerformance) {
        this.teamPerformance = teamPerformance;
    }

    /** Per staff member in a market: claims taken, approved, rejected, handed off, and time to decide. */
    @GetMapping("/team-performance")
    public TeamPerformanceResponse teamPerformance(@RequestParam String market, @RequestParam(required = false) Integer days) {
        return teamPerformance.forMarket(market, days);
    }
}
