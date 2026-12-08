package com.claims.backend.repository;

import com.claims.backend.model.Notification;
import com.claims.backend.model.enums.NotificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    /** The next emails due to be sent (index on status, next_attempt_at). */
    List<Notification> findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
        NotificationStatus status, Instant now);

    long countByStatus(NotificationStatus status);
}
