package com.claims.backend.repository;

import com.claims.backend.model.User;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    /** Emails are unique regardless of case (unique index on lower(email)). */
    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(String email);

    /**
     * A sign-in is recorded, not an edit of the account, so the audit columns are left
     * as they are.
     */
    @Modifying
    @Query("update User u set u.lastLoginAt = :at where u.id = :id")
    void updateLastLoginAt(UUID id, Instant at);

    @Modifying
    @Query("update User u set u.passwordHash = :hash where u.id = :id")
    void updatePasswordHash(UUID id, String hash);
}
