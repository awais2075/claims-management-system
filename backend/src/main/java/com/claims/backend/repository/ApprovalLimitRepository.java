package com.claims.backend.repository;

import com.claims.backend.model.ApprovalLimit;
import com.claims.backend.model.ApprovalLimitId;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ApprovalLimitRepository extends JpaRepository<ApprovalLimit, ApprovalLimitId> {

    List<ApprovalLimit> findByMarketCodeIn(Collection<String> marketCodes);

    /** Reads a limit and locks it, so two changes at once can't both record the same old value. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ApprovalLimit l WHERE l.roleCode = :roleCode AND l.marketCode = :marketCode")
    Optional<ApprovalLimit> findForUpdate(String roleCode, String marketCode);
}
