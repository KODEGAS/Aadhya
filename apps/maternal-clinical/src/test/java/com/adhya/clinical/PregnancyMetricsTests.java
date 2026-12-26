package com.adhya.clinical;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PregnancyMetricsTests {
    private static final LocalDate LMP = LocalDate.of(2026, 1, 1);

    private void assertMetrics(LocalDate referenceDate, int weeks, int days, int trimester) {
        PregnancyMetrics metrics = PregnancyMetrics.calculate(LMP, referenceDate);
        assertThat(metrics.weeks()).isEqualTo(weeks);
        assertThat(metrics.days()).isEqualTo(days);
        assertThat(metrics.trimester()).isEqualTo(trimester);
    }

    @Test
    void calculatesTrimesterAtDayBoundaries() {
        LocalDate lmp = LocalDate.of(2026, 1, 1);

        assertMetrics(lmp.plusDays(96), 13, 5, 1);
        assertMetrics(lmp.plusDays(97), 13, 6, 1);
        assertMetrics(lmp.plusDays(98), 14, 0, 2);
        assertMetrics(lmp.plusDays(195), 27, 6, 2);
        assertMetrics(lmp.plusDays(196), 28, 0, 3);
    }

    @Test
    void calculatesEddFromLmp() {
        assertThat(PregnancyMetrics.edd(LocalDate.of(2026, 1, 1)))
            .isEqualTo(LocalDate.of(2026, 10, 8));
    }

    @Test
    void neverReturnsNegativeGestationalAge() {
        LocalDate lmp = LocalDate.of(2026, 2, 1);
        PregnancyMetrics metrics = PregnancyMetrics.calculate(lmp, lmp.minusDays(1));
        assertThat(metrics.weeks()).isZero();
        assertThat(metrics.days()).isZero();
        assertThat(metrics.trimester()).isOne();
    }
}
