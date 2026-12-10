package com.claims.backend.repository;

import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.NotificationStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /**
     * Locks the next email due and returns it, skipping rows another instance has already
     * locked. With several app instances, each one claims different rows, so no email is picked
     * up twice. The lock is held until the caller's transaction ends.
     */
    @Query(value = """
        SELECT * FROM notifications
        WHERE status = 'PENDING' AND next_attempt_at <= :now
        ORDER BY next_attempt_at
        LIMIT 1
        FOR UPDATE SKIP LOCKED""", nativeQuery = true)
    Optional<Notification> lockNextDue(Instant now);

    /** Reads an email and locks it, waiting for any other transaction that holds it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT n FROM Notification n WHERE n.id = :id")
    Optional<Notification> findByIdForUpdate(UUID id);

    long countByStatus(NotificationStatus status);
}
