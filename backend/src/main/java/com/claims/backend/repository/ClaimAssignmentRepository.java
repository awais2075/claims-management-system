package com.claims.backend.repository;

import com.claims.backend.model.ClaimAssignment;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimAssignmentRepository extends JpaRepository<ClaimAssignment, UUID> {

    /** Who is working on the claim now: at most one per role. */
    List<ClaimAssignment> findByClaimIdAndEndedAtIsNull(UUID claimId);

    List<ClaimAssignment> findByClaimIdInAndEndedAtIsNull(Collection<UUID> claimIds);

    List<ClaimAssignment> findByClaimIdOrderByCreatedAtAsc(UUID claimId);

    List<ClaimAssignment> findByAssigneeIdAndEndedAtIsNull(UUID assigneeId);

    /** Active claims per person, for choosing whom to reassign to. */
    @Query("select a.assigneeId as userId, count(a) as total from ClaimAssignment a "
        + "where a.endedAt is null and a.assigneeId in :userIds group by a.assigneeId")
    List<Workload> countActiveByAssignee(Collection<UUID> userIds);

    interface Workload {
        UUID getUserId();

        long getTotal();
    }
}
