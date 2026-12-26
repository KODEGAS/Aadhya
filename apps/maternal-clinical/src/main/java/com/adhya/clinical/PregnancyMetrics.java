package com.adhya.clinical;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

record PregnancyMetrics(int weeks, int days, int trimester) {
    static final int STANDARD_DAYS = 280;

    static LocalDate edd(LocalDate lmp) {
        return lmp.plusDays(STANDARD_DAYS);
    }

    static PregnancyMetrics calculate(LocalDate lmp, LocalDate referenceDate) {
        long elapsed = ChronoUnit.DAYS.between(lmp, referenceDate);
        if (elapsed < 0) elapsed = 0;
        int weeks = (int) (elapsed / 7);
        int days = (int) (elapsed % 7);
        int trimester = elapsed <= 97 ? 1 : elapsed <= 195 ? 2 : 3;
        return new PregnancyMetrics(weeks, days, trimester);
    }
}
