package com.claims.backend.service;

import com.claims.backend.error.NotFoundException;
import com.claims.backend.model.Claim;
import com.claims.backend.repository.ClaimRepository;
import com.claims.backend.security.Actor;
import com.claims.backend.security.Permissions;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Loads a claim only if the person may see it: a claimant their own claims, staff the
 * claims in markets where they hold CLAIM_VIEW. Anything else looks missing (404), so
 * claim ids can't be probed.
 */
@Component
public class ClaimAccess {

    private final ClaimRepository claims;

    public ClaimAccess(ClaimRepository claims) {
        this.claims = claims;
    }

    public Claim viewable(UUID claimId, Actor actor) {
        return claims.findById(claimId).filter(c -> canView(c, actor)).orElseThrow(() -> notFound(claimId));
    }

    /** Same as {@link #viewable}, and locks the claim row for the rest of the transaction. */
    public Claim forUpdate(UUID claimId, Actor actor) {
        return claims.findForUpdate(claimId).filter(c -> canView(c, actor)).orElseThrow(() -> notFound(claimId));
    }

    public static boolean canView(Claim claim, Actor actor) {
        if (actor.isClaimant()) {
            return claim.getClaimantId().equals(actor.id());
        }
        return actor.isStaff() && actor.can(Permissions.CLAIM_VIEW, claim.getMarketCode());
    }

    private static NotFoundException notFound(UUID claimId) {
        return new NotFoundException("Claim not found: " + claimId);
    }
}
