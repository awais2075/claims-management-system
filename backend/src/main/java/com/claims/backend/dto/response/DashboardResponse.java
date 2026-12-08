package com.claims.backend.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Set;

/**
 * Counts for the home screen. Claimants: their claims by status. Staff: claims by status in
 * their markets, how many they're working on, and how many are waiting to be picked up.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DashboardResponse(Map<String, Long> claimsByStatus, Long assignedToMe, Long waitingInQueue, Set<String> markets) {
}
