package com.claims.backend.repository;

import com.claims.backend.model.Claim;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, UUID>, JpaSpecificationExecutor<Claim> {

    /**
     * Loads the claim and locks its row until the transaction ends, so two people
     * acting on the same claim at once are handled one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Claim c where c.id = :id")
    Optional<Claim> findForUpdate(UUID id);

    @Query("select c.statusCode as status, count(c) as total from Claim c where c.claimantId = :claimantId group by c.statusCode")
    List<StatusCount> countByStatusForClaimant(UUID claimantId);

    @Query("select c.statusCode as status, count(c) as total from Claim c where c.marketCode in :markets group by c.statusCode")
    List<StatusCount> countByStatusInMarkets(Collection<String> markets);

    /** Open claims per market and sub-status, with the oldest submission in each (for the backlog gauges). */
    @Query("""
        SELECT c.marketCode AS market, c.subStatusCode AS stage, COUNT(c) AS total, MIN(c.createdAt) AS oldest
        FROM Claim c WHERE c.closedAt IS NULL GROUP BY c.marketCode, c.subStatusCode""")
    List<OpenClaims> countOpenByMarketAndStage();

    interface OpenClaims {
        String getMarket();

        String getStage();

        long getTotal();

        Instant getOldest();
    }

    interface StatusCount {
        String getStatus();

        long getTotal();
    }
}
