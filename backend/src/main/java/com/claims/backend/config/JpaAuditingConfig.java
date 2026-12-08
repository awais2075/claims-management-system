package com.claims.backend.config;

import com.claims.backend.model.SystemUser;
import com.claims.backend.security.CurrentUser;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Turns on JPA auditing for the four audit columns (D21). */
@Configuration
@EnableJpaAuditing(auditorAwareRef = "auditorAware")
public class JpaAuditingConfig {

    /**
     * Who to record in created_by and updated_by: the signed-in user, or the SYSTEM
     * user when no one is signed in (seed data, background jobs).
     */
    @Bean
    AuditorAware<UUID> auditorAware(CurrentUser currentUser) {
        return () -> currentUser.id().or(() -> Optional.of(SystemUser.ID));
    }
}
