package com.claims.backend.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** F5 (review 2026-12-11): only real conflicts are reported as "changed by someone else". */
class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    private static DataIntegrityViolationException violation(String sqlState) {
        return new DataIntegrityViolationException("x", new RuntimeException(new SQLException("db", sqlState)));
    }

    @Test
    void aUniqueOrExclusionViolationIsAConflict() {
        for (var state : new String[] {"23505", "23P01"}) {
            var problem = handler.dataIntegrity(violation(state));
            assertThat(problem.getStatus()).isEqualTo(409);
            assertThat(problem.getProperties()).containsEntry("code", "CONCURRENT_CHANGE");
        }
    }

    @Test
    void anyOtherDataErrorIsAnInternalError() {
        for (var state : new String[] {"23503", "23502", "23514", "22P02", null}) {
            var problem = handler.dataIntegrity(violation(state));
            assertThat(problem.getStatus()).isEqualTo(500);
            assertThat(problem.getProperties()).containsEntry("code", "INTERNAL_ERROR");
        }
    }
}
