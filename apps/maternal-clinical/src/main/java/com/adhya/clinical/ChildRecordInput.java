package com.adhya.clinical;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

final class ChildRecordInput {
    private ChildRecordInput() {}

    static ObjectNode validate(String section, ObjectNode body, ObjectNode child) {
        String kind = switch (section) {
            case "vaccinations" -> "vaccines";
            case "special-care" -> "special";
            default -> section;
        };
        ObjectNode value = switch(kind) {
            case "growth" -> {
                var item = fields(body,"date","weightKg","heightCm","method","observations","followUp",
                    "intervention","supplementDate","reviewRequired");
                positive(item,"weightKg"); if (item.hasNonNull("heightCm")) positive(item,"heightCm");
                choice(item,"method","STANDING","RECUMBENT"); yield item;
            }
            case "vaccines" -> {
                var item = fields(body,"date","code","batch","aefi","bcgScar","remarks");
                text(item,"code",64); text(item,"batch",120); yield item;
            }
            case "visits" -> {
                var item = fields(body,"date","n","skin","eyes","cord","stool","tempC","ebf","attachment",
                    "complications","nextClinic","nextEducation","recommendations");
                nonnegative(item,"n"); yield item;
            }
            case "feeding" -> fields(body,"date","slot","ebf","cf","familyFood","remarks",
                "cfStartMonths","cfStartDays","bfStopYears","bfStopMonths");
            case "supplements" -> {
                var item = fields(body,"date","type","slotMonths","quantity","nextDue","remarks");
                choice(item,"type","VITAMIN_A","MICRONUTRIENT","DEWORMING"); yield item;
            }
            case "assessments" -> {
                var item = fields(body,"date","kind","slot","answers","observer","status","remarks","followUp","referral");
                choice(item,"kind","vision","hearing","development");
                nonnegative(item,"slot");
                var answers = item.path("answers");
                if (!answers.isObject() || answers.isEmpty() || answers.size() > 80)
                    throw ApiProblem.bad("Provide the assessment answers.");
                answers.forEach(answer -> {
                    if (!answer.isTextual() || !Set.of("YES","NO","NA").contains(answer.asText()))
                        throw ApiProblem.bad("Check the assessment answers.");
                });
                if (item.has("referral")) choice(item,"referral","NONE","REFERRED","COMPLETED");
                yield item.put("status","DRAFT");
            }
            case "dental" -> {
                var item = fields(body,"date","slotMonths","teeth","condition","observations","followUp","referral");
                nonnegative(item,"teeth");
                choice(item,"condition","HEALTHY","UNHEALTHY");
                yield item.put("status","DRAFT");
            }
            case "risks" -> {
                var item = fields(body,"identified","code","description","visitDates","status","action","followUp","followUpResult");
                text(item,"code",64); text(item,"description",500);
                choice(item,"status","OPEN","MONITORING","RESOLVED");
                if (!item.path("visitDates").isArray()) item.putArray("visitDates");
                item.path("visitDates").forEach(visitDate -> date(JsonNodeFactory.instance.objectNode().set("date",visitDate),"date"));
                yield item;
            }
            default -> {
                var item = fields(body,"date","concern","condition","reason","abnormal","action","referral","followObs","followUp");
                text(item,"concern",400);
                choice(item,"condition","OPEN","IMPROVING","RESOLVED");
                yield item;
            }
        };
        for (String field : List.of("followUp","supplementDate","nextDue","nextClinic","nextEducation"))
            if (value.has(field)) date(value,field);
        LocalDate recorded = date(value, kind.equals("risks") ? "identified" : "date");
        LocalDate birth = LocalDate.parse(child.path("dob").asText());
        if (recorded.isBefore(birth) || recorded.isAfter(LocalDate.now(java.time.ZoneId.of("Asia/Colombo"))) || !recorded.isBefore(birth.plusMonths(61)))
            throw ApiProblem.bad("The record date is outside the CHDR age range or is in the future.");
        return value;
    }

    private static ObjectNode fields(ObjectNode body, String... names) {
        var result = JsonNodeFactory.instance.objectNode();
        for (String name : names) if (body.hasNonNull(name)) result.set(name, body.get(name));
        return result;
    }

    private static void text(ObjectNode value, String name, int limit) {
        if (!value.path(name).isTextual() || value.path(name).asText().isBlank() || value.path(name).textValue().length() > limit)
            throw ApiProblem.bad("Check " + name + ".");
    }

    private static void choice(ObjectNode value, String name, String... choices) {
        if (!Set.of(choices).contains(value.path(name).asText())) throw ApiProblem.bad("Check " + name + ".");
    }

    private static void positive(ObjectNode value, String name) {
        if (!value.path(name).isNumber() || value.path(name).asDouble() <= 0 || !Double.isFinite(value.path(name).asDouble()))
            throw ApiProblem.bad("Check " + name + ".");
    }

    private static void nonnegative(ObjectNode value, String name) {
        if (!value.path(name).canConvertToInt() || !value.path(name).isIntegralNumber() || value.path(name).asInt() < 0)
            throw ApiProblem.bad("Check " + name + ".");
    }

    private static LocalDate date(ObjectNode value, String name) {
        try { return LocalDate.parse(value.path(name).asText()); }
        catch (java.time.format.DateTimeParseException ex) { throw ApiProblem.bad("Check " + name + "."); }
    }
}
