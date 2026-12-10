package com.claims.backend.controller;

import com.claims.backend.dto.response.ExposureResponse;
import com.claims.backend.dto.response.TeamPerformanceResponse;
import com.claims.backend.service.ExposureService;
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
    private final ExposureService exposure;

    public ReportController(TeamPerformanceService teamPerformance, ExposureService exposure) {
        this.teamPerformance = teamPerformance;
        this.exposure = exposure;
    }

    /** Outstanding liability on the market's open claims, in its currency: total, breakdowns, and each claim's estimate. */
    @GetMapping("/exposure")
    public ExposureResponse exposure(@RequestParam String market) {
        return exposure.forMarket(market);
    }

    /** Per staff member in a market: claims taken, approved, rejected, handed off, and time to decide. */
    @GetMapping("/team-performance")
    public TeamPerformanceResponse teamPerformance(@RequestParam String market, @RequestParam(required = false) Integer days) {
        return teamPerformance.forMarket(market, days);
    }
}
