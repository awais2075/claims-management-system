package com.claims.backend.repository;

import com.claims.backend.model.Claim;
import com.claims.backend.model.ClaimAssignment;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Filters for claim lists and work queues. Claims and assignments are joined by id only (no JPA relationships). */
public final class ClaimSpecifications {

    private static final Set<String> SURVEY_STAGE = Set.of("SURVEY_REQUIRED", "SURVEY_SCHEDULED", "SURVEY_COMPLETED");

    private ClaimSpecifications() {
    }

    public static Specification<Claim> ofClaimant(UUID claimantId) {
        return (root, query, cb) -> cb.equal(root.get("claimantId"), claimantId);
    }

    public static Specification<Claim> inMarkets(Collection<String> markets) {
        return (root, query, cb) -> markets.isEmpty() ? cb.disjunction() : root.get("marketCode").in(markets);
    }

    /** Matches when the value is given; no filter when it's null or blank. */
    public static Specification<Claim> equalTo(String attribute, String value) {
        return (root, query, cb) -> value == null || value.isBlank()
            ? cb.conjunction()
            : cb.equal(root.get(attribute), value.trim().toUpperCase());
    }

    public static Specification<Claim> claimNumberContains(String text) {
        return (root, query, cb) -> text == null || text.isBlank()
            ? cb.conjunction()
            : cb.like(cb.upper(root.get("claimNumber")), "%" + text.trim().toUpperCase() + "%");
    }

    public static Specification<Claim> open() {
        return (root, query, cb) -> cb.isNull(root.get("closedAt"));
    }

    /** Claims the person is working on now, in any role. */
    public static Specification<Claim> assignedTo(UUID userId) {
        return (root, query, cb) -> {
            var sub = query.subquery(UUID.class);
            var a = sub.from(ClaimAssignment.class);
            sub.select(a.get("id")).where(
                cb.equal(a.get("claimId"), root.get("id")),
                cb.isNull(a.get("endedAt")),
                cb.equal(a.get("assigneeId"), userId));
            return cb.exists(sub);
        };
    }

    /**
     * Open claims waiting in the queue: nobody holds the role the claim needs next (a
     * surveyor in the survey stage, otherwise a reviewer).
     */
    public static Specification<Claim> waitingForPickUp() {
        return (root, query, cb) -> {
            var inSurveyStage = root.get("subStatusCode").in(SURVEY_STAGE);
            var noSurveyor = cb.not(cb.exists(activeAssignmentWithRole(root, query, cb, "SURVEYOR")));
            var noReviewer = cb.not(cb.exists(activeAssignmentWithRole(root, query, cb, "REVIEWER")));
            return cb.and(cb.isNull(root.get("closedAt")),
                cb.or(cb.and(inSurveyStage, noSurveyor), cb.and(cb.not(inSurveyStage), noReviewer)));
        };
    }

    private static Subquery<UUID> activeAssignmentWithRole(
            Root<Claim> root, CriteriaQuery<?> query, CriteriaBuilder cb, String role) {
        var sub = query.subquery(UUID.class);
        var a = sub.from(ClaimAssignment.class);
        return sub.select(a.get("id")).where(
            cb.equal(a.get("claimId"), root.get("id")),
            cb.isNull(a.get("endedAt")),
            cb.equal(a.get("assignmentRole"), role));
    }
}
