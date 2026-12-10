package com.claims.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The per-claim estimate: max(0, min(base, sum insured) - excess). */
class ExposureServiceTest {

    static ExposureService.Row row(String claimed, String assessed) {
        return new ExposureService.Row(UUID.randomUUID(), "SG-MOT-2026-000001", "MOTOR", "UNDER_REVIEW", "SGD",
            claimed == null ? null : new BigDecimal(claimed), assessed == null ? null : new BigDecimal(assessed),
            new BigDecimal("60000.00"), new BigDecimal("600.00"));
    }

    @Test
    void claimedAmountLessTheExcess() {
        var e = ExposureService.estimate(row("8500.00", null));
        assertThat(e.basis()).isEqualTo("CLAIMED");
        assertThat(e.estimate()).isEqualByComparingTo("7900.00");
    }

    @Test
    void theSurveyorsAssessmentWinsOverTheClaimedAmount() {
        var e = ExposureService.estimate(row("8500.00", "3000.00"));
        assertThat(e.basis()).isEqualTo("ASSESSED");
        assertThat(e.estimate()).isEqualByComparingTo("2400.00");
    }

    @Test
    void cappedAtTheSumInsured() {
        assertThat(ExposureService.estimate(row("90000.00", null)).estimate()).isEqualByComparingTo("59400.00");
    }

    @Test
    void neverNegativeWhenTheLossIsBelowTheExcess() {
        assertThat(ExposureService.estimate(row("400.00", null)).estimate()).isEqualByComparingTo("0");
    }

    @Test
    void noAmountMeansNotEstimatedRatherThanZero() {
        var e = ExposureService.estimate(row(null, null));
        assertThat(e.basis()).isEqualTo("NONE");
        assertThat(e.estimate()).isNull();
    }
}
