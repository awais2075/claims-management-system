package com.claims.backend.config;

import com.claims.backend.model.SystemUser;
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
     * Who to record in created_by and updated_by. Until sign-in exists (Spring
     * Security comes later), every change is recorded as the SYSTEM user.
     */
    @Bean
    AuditorAware<UUID> auditorAware() {
        return () -> Optional.of(SystemUser.ID);
    }
}
