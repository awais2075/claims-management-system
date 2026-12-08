package com.claims.backend.repository;

import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.NotificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** The next emails due to be sent (index on status, next_attempt_at). */
    List<Notification> findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
        NotificationStatus status, Instant now);

    long countByStatus(NotificationStatus status);

    /**
     * Records that an email was handed to Kafka. The status becomes PUBLISHED only if it's
     * still PENDING: the consumer may already have sent it, and SENT is never overwritten.
     */
    @Modifying
    @Query("""
        UPDATE Notification n
        SET n.publishedAt = COALESCE(n.publishedAt, :at),
            n.status = CASE WHEN n.status = 'PENDING' THEN 'PUBLISHED' ELSE n.status END
        WHERE n.id = :id""")
    int markPublished(UUID id, Instant at);
}
