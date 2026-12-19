package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.ClinicalRecords.Record;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!care-operations")
class CareCalendar {
    record ForecastEntry(String code, String label, String dose, LocalDate due, String status, String immunizationId) {}
    record Forecast(String policyVersion, String source, LocalDate asOf, List<ForecastEntry> entries) {}
    record Reminder(String key, String type, String childId, String childName, String appointmentId,
                    LocalDate date, String detail, List<String> recipients, String severity) {
        String scopeId() { return childId.isEmpty() ? appointmentId : childId; }
    }
    private static final List<String> FAMILY_CARE = List.of("MOTHER","PHM");
    private static final List<String> CARE_TEAM = List.of("PHM");

    private final ClinicalRecords records;
    private final CareSchedule schedule;

    CareCalendar(ClinicalRecords records, CareSchedule schedule) {
        this.records = records;
        this.schedule = schedule;
    }

    Forecast forecast(Record child) {
        return forecast(child, records.childEntries("vaccines",child.id()), CareSchedule.today());
    }

    Map<String,Forecast> forecasts(List<Record> children) {
        LocalDate today = CareSchedule.today();
        if (schedule.active(today) == null) return Map.of();
        var administered = records.childEntries("vaccines",children.stream().map(Record::id).toList()).stream()
            .collect(Collectors.groupingBy(Record::child));
        var result = new LinkedHashMap<String,Forecast>();
        for (Record child : children) result.put(child.id(), forecast(child,administered.getOrDefault(child.id(),List.of()),today));
        return result;
    }

    Forecast forecast(Record child, List<Record> administered, LocalDate today) {
        var policy = schedule.active(today);
        if (policy == null) return new Forecast(null,null,today,List.of());
        LocalDate birth = LocalDate.parse(child.data().path("dob").asText());
        if (!today.isBefore(birth.plusMonths(61))) return new Forecast(policy.version(),policy.source(),today,List.of());
        var byDose = new LinkedHashMap<String,Record>();
        for (Record entry : administered) byDose.put(entry.data().path("code").asText(), entry);
        var entries = new ArrayList<ForecastEntry>();
        for (var rule : policy.vaccines()) {
            Record given = byDose.get(rule.code());
            LocalDate due = birth.plusMonths(rule.ageMonths());
            String state = "SCHEDULED";
            if (rule.afterCode() != null) {
                Record earlier = byDose.get(rule.afterCode());
                if (earlier == null) due = null;
                else {
                    LocalDate interval = LocalDate.parse(earlier.data().path("date").asText()).plusDays(rule.intervalDays());
                    if (interval.isAfter(due)) due = interval;
                }
            }
            if (given != null) state = "GIVEN";
            else if (rule.requiresAbsentBcgScar() && !absentScar(byDose.get("BCG"))) {
                due = null;
                state = "CONDITIONAL";
            } else if (due == null) state = "WAITING_FOR_PRIOR_DOSE";
            else if (today.isAfter(due.plusDays(rule.graceDays()))) state = "OVERDUE";
            else if (!today.isBefore(due)) state = "DUE";
            entries.add(new ForecastEntry(rule.code(),rule.label(),rule.dose(),due,state,given == null ? null : given.id()));
        }
        return new Forecast(policy.version(),policy.source(),today,List.copyOf(entries));
    }

    List<Reminder> reminders(Actor actor) {
        if (!actor.mother() && !actor.provider() && !actor.midwife()) return List.of();
        LocalDate today = CareSchedule.today();
        var result = new LinkedHashMap<String,Reminder>();
        var children = records.listVisible("children", actor);
        var data = new LinkedHashMap<String,Map<String,List<Record>>>();
        List<String> childIds = children.stream().map(Record::id).toList();
        for (String kind : List.of("vaccines","visits","growth","assessments","risks","special","dental","supplements")) {
            data.put(kind, records.childEntries(kind, childIds).stream()
                .filter(record -> record.child() != null).collect(Collectors.groupingBy(Record::child)));
        }
        for (Record child : children) {
            JsonNode fields = child.data();
            LocalDate birth = LocalDate.parse(fields.path("dob").asText());
            if (!today.isBefore(birth.plusMonths(61))) continue;
            addScheduled(result, child, birth, today, data);
            addRecordReminders(result, child, today, data);
        }
        for (Record appointment : records.listVisible("appointments", actor)) {
            var date = date(appointment.data(),"date");
            if (date == null || date.isAfter(today.plusDays(7))) continue;
            String status = appointment.data().path("status").asText();
            if (!Set.of("SCHEDULED","MISSED").contains(status)) continue;
            boolean missed = "MISSED".equals(status);
            var key = "appointment-" + appointment.id() + "-" + date;
            result.put(key, new Reminder(key,missed ? "APPOINTMENT_MISSED" : "APPOINTMENT_DUE","",
                appointment.data().path("patientName").asText(),appointment.id(),date,
                missed ? "Missed appointment follow-up" : "Appointment follow-up",FAMILY_CARE,
                missed || date.isBefore(today) ? "WARNING" : "INFO"));
        }
        String audience = actor.mother() ? "MOTHER" : "PHM";
        return result.values().stream().filter(item -> item.recipients().contains(audience))
            .sorted(Comparator.comparing(Reminder::date).thenComparing(Reminder::key)).toList();
    }

    private void addScheduled(Map<String,Reminder> result, Record child, LocalDate birth, LocalDate today,
                              Map<String,Map<String,List<Record>>> data) {
        var policy = schedule.active(today);
        if (policy == null) return;
        var forecast = forecast(child, entries(data,"vaccines",child), today);
        for (var dose : forecast.entries()) {
            if (!Set.of("SCHEDULED","DUE","OVERDUE").contains(dose.status()) || dose.due().isAfter(today.plusDays(30))) continue;
            boolean late = dose.status().equals("OVERDUE");
            add(result,child,"vax-" + child.id() + "-" + dose.code() + "-" + dose.due(),late ? "VAX_MISSED" : "VAX_DUE",
                dose.due(),dose.label() + " · " + dose.dose(),FAMILY_CARE,late ? "WARNING" : "INFO");
        }
        for (var visit : policy.visits()) {
            LocalDate start = birth.plusDays(visit.startDay());
            LocalDate end = birth.plusDays(visit.endDay());
            if (today.isBefore(start) || entries(data,"visits",child).stream().anyMatch(row -> row.data().path("n").asInt() == visit.number())) continue;
            boolean late = today.isAfter(end);
            add(result,child,"visit-" + child.id() + "-" + visit.number() + "-" + end,late ? "VISIT_MISSED" : "VISIT_DUE",
                end,"Home visit " + visit.number(),CARE_TEAM,late ? "WARNING" : "INFO");
        }
        for (var rule : policy.assessments()) {
            LocalDate due = birth.plusMonths(rule.ageMonths());
            if (today.isBefore(due) || entries(data,"assessments",child).stream().anyMatch(row ->
                rule.kind().equals(row.data().path("kind").asText()) && row.data().path("slot").asInt() == rule.ageMonths()
                    && "VERIFIED".equals(row.data().path("status").asText()))) continue;
            add(result,child,"assessment-" + child.id() + "-" + rule.kind() + "-" + due,"ASSESSMENT_DUE",due,
                "Review " + rule.kind() + " assessment",CARE_TEAM,today.isAfter(due.plusDays(rule.graceDays())) ? "WARNING" : "INFO");
        }
    }

    private void addRecordReminders(Map<String,Reminder> result, Record child, LocalDate today,
                                    Map<String,Map<String,List<Record>>> data) {
        for (String kind : List.of("growth","assessments","risks","special","dental","visits")) {
            for (Record record : entries(data,kind,child)) {
                JsonNode fields = record.data();
                if ("RESOLVED".equals(fields.path("status").asText()) || "RESOLVED".equals(fields.path("condition").asText())) continue;
                var due = date(fields,"followUp");
                if (due == null) due = date(fields,"nextClinic");
                if (due != null && !due.isAfter(today.plusDays(7)))
                    add(result,child,"fu-" + child.id() + "-" + due,"FOLLOW_UP",due,"Care-team follow-up",FAMILY_CARE,"WARNING");
                if (fields.path("reviewRequired").asBoolean()) {
                    var reviewDate = date(fields,"date");
                    if (reviewDate != null) add(result,child,"review-" + record.id() + "-" + record.version(),
                        kind.equals("growth") ? "GROWTH" : "SCREEN_CONCERN",reviewDate,
                        "Advisory flag for care-team review",CARE_TEAM,"WARNING");
                }
            }
        }
        var supplements = entries(data,"supplements",child);
        for (var record : supplements) {
            LocalDate due = date(record.data(),"nextDue");
            if (due == null || due.isAfter(today.plusDays(14))) continue;
            String type = record.data().path("type").asText();
            if (supplements.stream().anyMatch(other -> !Objects.equals(record.id(),other.id()) &&
                type.equals(other.data().path("type").asText()) && date(other.data(),"date") != null &&
                !date(other.data(),"date").isBefore(due))) continue;
            add(result,child,"supp-" + record.id(),"SUPPLEMENT_DUE",due,type,FAMILY_CARE,
                due.isBefore(today) ? "WARNING" : "INFO");
        }
    }

    private static List<Record> entries(Map<String,Map<String,List<Record>>> data, String kind, Record child) {
        return data.getOrDefault(kind,Map.of()).getOrDefault(child.id(),List.of());
    }

    private static boolean absentScar(Record bcg) {
        return bcg != null && "ABSENT".equals(bcg.data().path("bcgScar").asText());
    }

    private static LocalDate date(JsonNode data, String field) {
        if (!data.hasNonNull(field)) return null;
        try { return LocalDate.parse(data.path(field).asText()); }
        catch (java.time.format.DateTimeParseException invalid) { return null; }
    }

    private static void add(Map<String,Reminder> result, Record child, String key, String type,
                            LocalDate date,String detail,List<String> recipients,String severity) {
        result.put(key,new Reminder(key,type,child.id(),child.data().path("name").asText(),"",date,detail,recipients,severity));
    }
}
