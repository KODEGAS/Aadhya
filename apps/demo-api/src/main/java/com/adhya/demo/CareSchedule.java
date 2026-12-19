package com.adhya.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!care-operations")
class CareSchedule {
    record Policy(String version, String source, LocalDate effectiveFrom, List<Vaccine> vaccines,
                  List<Visit> visits, List<Assessment> assessments) {}
    record Vaccine(String code, String label, String dose, int ageMonths, int graceDays,
                   String afterCode, int intervalDays, boolean requiresAbsentBcgScar) {}
    record Visit(int number, int startDay, int endDay) {}
    record Assessment(String kind, int ageMonths, int graceDays) {}

    private final Policy policy;

    CareSchedule(ObjectMapper json, @Value("${adhya.chdr-schedule-file}") String file) throws IOException {
        policy = file.isBlank() ? null : json.readValue(Path.of(file).toFile(), Policy.class);
        if (policy != null) validate(policy);
    }

    Policy active(LocalDate date) {
        return policy == null || date.isBefore(policy.effectiveFrom()) ? null : policy;
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Colombo"));
    }

    private static void validate(Policy policy) {
        if (policy.version() == null || !policy.version().matches("[A-Za-z0-9_.-]{1,40}") ||
            policy.source() == null || policy.source().isBlank() || policy.effectiveFrom() == null ||
            policy.vaccines() == null || policy.visits() == null || policy.assessments() == null)
            throw new IllegalArgumentException("The CHDR policy must have a version, approval source, effective date and rule lists.");
        var codes = new HashSet<String>();
        for (Vaccine rule : policy.vaccines()) {
            if (rule.code() == null || !rule.code().matches("[A-Za-z0-9_.-]{1,40}") || !codes.add(rule.code()) ||
                rule.label() == null || rule.label().isBlank() || rule.dose() == null || rule.dose().isBlank() ||
                rule.ageMonths() < 0 || rule.ageMonths() > 60 || rule.graceDays() < 0 || rule.intervalDays() < 0)
                throw new IllegalArgumentException("Invalid CHDR vaccine rule.");
        }
        for (Vaccine rule : policy.vaccines()) {
            if (rule.afterCode() != null && (!codes.contains(rule.afterCode()) || rule.code().equals(rule.afterCode())))
                throw new IllegalArgumentException("An immunization rule refers to an invalid prior dose.");
        }
        var visitNumbers = new HashSet<Integer>();
        for (Visit rule : policy.visits()) {
            if (rule.number() < 1 || !visitNumbers.add(rule.number()) ||
                rule.startDay() < 0 || rule.endDay() < rule.startDay() || rule.endDay() > 60)
                throw new IllegalArgumentException("Invalid CHDR newborn visit rule.");
        }
        var assessmentSlots = new HashSet<String>();
        for (Assessment rule : policy.assessments()) {
            if (rule.kind() == null || !Set.of("vision","hearing","development").contains(rule.kind()) ||
                rule.ageMonths() < 0 || rule.ageMonths() > 60 || rule.graceDays() < 0 ||
                !assessmentSlots.add(rule.kind() + "-" + rule.ageMonths()))
                throw new IllegalArgumentException("Invalid CHDR assessment rule.");
        }
    }
}
