package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
class FhirAdapter {
    private static final String DEMO_NS = "https://example.test/adhya-demo/";
    private static final DateTimeFormatter INSTANT = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX");
    private final RestClient fhir;

    FhirAdapter(@Value("${adhya.fhir-url}") String uri) { fhir = ActorContext.client(uri); }

    JsonNode capabilities() { return fetch("/metadata"); }

    void verify() {
        JsonNode meta = capabilities();
        if (!"4.0.1".equals(meta.path("fhirVersion").asText()))
            throw ApiProblem.unavailable("The demo requires a FHIR R4 endpoint.");
        var types = new java.util.HashSet<String>();
        meta.path("rest").forEach(rest -> rest.path("resource").forEach(res -> types.add(res.path("type").asText())));
        if (!types.containsAll(Set.of("Patient", "RelatedPerson", "EpisodeOfCare", "Observation", "DiagnosticReport",
            "Encounter", "Immunization", "MedicationRequest", "MedicationAdministration",
            "Condition", "QuestionnaireResponse", "Appointment", "Organization", "ImmunizationRecommendation",
            "Provenance", "AuditEvent")))
            throw ApiProblem.unavailable("The configured FHIR R4 endpoint omits required demo resources.");
    }

    private JsonNode fetch(String path) {
        try {
            return fhir.get().uri(path).header("Accept", "application/fhir+json")
                .retrieve().body(JsonNode.class);
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR is temporarily unavailable.");
        }
    }

    JsonNode patient(String id, boolean everything) {
        JsonNode payload = fetch("/Patient/mother-" + id + (everything ? "/$everything" : ""));
        if (everything && payload instanceof ObjectNode bundle && bundle.path("entry").isArray()) {
            var safe = instance.arrayNode();
            bundle.path("entry").forEach(entry -> {
                if (!"AuditEvent".equals(entry.path("resource").path("resourceType").asText())) safe.add(entry);
            });
            bundle.set("entry", safe);
            if (bundle.has("total")) bundle.put("total", safe.size());
        }
        return payload;
    }

    static void tagCommand(ObjectNode resource, java.util.UUID command) {
        resource.withObjectProperty("meta").withArray("tag").addObject()
            .put("system", DEMO_NS + "command").put("code", command.toString());
    }

    static ObjectNode provenance(java.util.UUID id, ActorContext.Actor actor, String action,
                                 String reason, ArrayNode mapped) {
        var value = resource("Provenance", "prv-" + id)
            .put("recorded", java.time.OffsetDateTime.now().format(INSTANT));
        var targets = value.putArray("target");
        mapped.forEach(item -> targets.addObject().put("reference",
            item.path("resourceType").asText() + "/" + item.path("id").asText()));
        value.putObject("activity").put("text", action);
        if (!reason.isBlank()) value.putArray("reason").addObject().put("text", reason);
        var agent = value.putArray("agent").addObject();
        agent.putArray("role").addObject().put("text", actor.role());
        actor(agent.putObject("who"), actor);
        return value;
    }

    static ObjectNode auditEvent(java.util.UUID id, String service, ActorContext.Actor actor, String action,
                                 String target, String outcome, String requestId) {
        var value = resource("AuditEvent", "audit-" + id)
            .put("recorded", java.time.OffsetDateTime.now().format(INSTANT))
            .put("outcome", "SUCCESS".equals(outcome) ? "0" : "8");
        value.putObject("type").put("system", "http://terminology.hl7.org/CodeSystem/audit-event-type").put("code", "rest");
        value.putArray("subtype").addObject().put("system", DEMO_NS + "audit-action").put("code", action);
        value.put("action", switch (action) {
            case "CREATE" -> "C";
            case "READ", "EXPORT" -> "R";
            case "UPDATE", "VERIFY" -> "U";
            default -> "E";
        });
        var agent = value.putArray("agent").addObject().put("requestor", true);
        actor(agent.putObject("who"), actor);
        var source = value.putObject("source").putObject("observer");
        source.putObject("identifier").put("system", DEMO_NS + "service").put("value", service);
        var entity = value.putArray("entity").addObject().put("name", target);
        if (requestId != null && !requestId.isBlank())
            entity.putArray("detail").addObject().put("type", "request-id").put("valueString", requestId);
        return value;
    }

    private static void actor(ObjectNode reference, ActorContext.Actor actor) {
        reference.put("display", actor.name()).putObject("identifier")
            .put("system", DEMO_NS + "iam-account").put("value", actor.id());
    }

    void write(ArrayNode resources) {
        if (resources.isEmpty()) return;
        try {
            if (resources.size() == 1) {
                JsonNode resource = resources.get(0);
                fhir.put().uri("/{type}/{id}", resource.path("resourceType").asText(), resource.path("id").asText())
                    .header("Content-Type", "application/fhir+json").body(resource).retrieve().toBodilessEntity();
                return;
            }
            var bundle = instance.objectNode().put("resourceType", "Bundle").put("type", "transaction");
            var entries = bundle.putArray("entry");
            resources.forEach(resource -> {
                var entry = entries.addObject();
                entry.set("resource", resource);
                entry.putObject("request").put("method", "PUT")
                    .put("url", resource.path("resourceType").asText() + "/" + resource.path("id").asText());
            });
            fhir.post().uri("").header("Content-Type", "application/fhir+json")
                .body(bundle).retrieve().toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 422) {
                throw new ApiProblem(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "FHIR rejected this demo record. Check its values before submitting a new command.");
            }
            throw ApiProblem.unavailable("FHIR has not confirmed the record. The command is queued for retry.");
        } catch (RestClientException ex) {
            throw ApiProblem.unavailable("FHIR has not confirmed the record. The command is queued for retry.");
        }
    }

    boolean confirmed(ArrayNode resources, String commandId) {
        for (JsonNode resource : resources) {
            try {
                JsonNode stored = fhir.get().uri("/{type}/{id}", resource.path("resourceType").asText(),
                    resource.path("id").asText()).header("Accept", "application/fhir+json").retrieve().body(JsonNode.class);
                boolean found = false;
                if (stored != null) for (JsonNode tag : stored.path("meta").path("tag"))
                    if ((DEMO_NS + "command").equals(tag.path("system").asText())
                            && commandId.equals(tag.path("code").asText())) found = true;
                if (!found) return false;
            } catch (RestClientException ex) { return false; }
        }
        return true;
    }

    ArrayNode map(String kind, String id, String mother, String child, ObjectNode p) {
        ArrayNode result = instance.arrayNode();
        String subject = "Patient/" + (child == null ? "mother-" + mother : "child-" + child);
        String date = text(p, "date", text(p, "identified", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Colombo")).toString()));
        ObjectNode r;
        switch (kind) {
            case "mothers", "children" -> {
                r = resource("Patient", (kind.equals("children") ? "child-" : "mother-") + id);
                r.putArray("name").addObject().put("text", p.path("name").asText());
                r.put("birthDate", p.path("dob").asText());
                r.put("gender", p.path("sex").asText().equals("M") ? "male" : "female");
                r.putArray("identifier").addObject().put("system", DEMO_NS + (child == null ? "opd" : "chdr"))
                    .put("value", text(p, child == null ? "opd" : "regNo", id));
                if (p.hasNonNull("phone")) r.putArray("telecom").addObject().put("system", "phone").put("value", p.get("phone").asText());
                result.add(r);
                if (child != null && !mother.isBlank()) {
                    var caregiver = resource("RelatedPerson", "caregiver-" + id).put("active", true);
                    ref(caregiver, "patient", subject);
                    caregiver.putArray("name").addObject().put("text", text(p, "motherName", "Demo caregiver"));
                    caregiver.putArray("identifier").addObject().put("system", DEMO_NS + "maternal-reference").put("value", "Patient/mother-" + mother);
                    caregiver.putArray("relationship").addObject().putArray("coding").addObject()
                        .put("system", "http://terminology.hl7.org/CodeSystem/v3-RoleCode").put("code", "MTH");
                    result.add(caregiver);
                }
                return result;
            }
            case "clinics" -> {
                r = resource("Organization", "clinic-" + id).put("active", true).put("name", p.path("name").asText());
            }
            case "pregnancies" -> {
                r = resource("EpisodeOfCare", "pregnancy-" + id)
                    .put("status", "ACTIVE".equals(p.path("status").asText()) ? "active" : "finished");
                ref(r, "patient", subject);
                r.putObject("period").put("start", p.path("lmp").asText());
            }
            case "observations", "growth" -> {
                r = resource("Observation", kind + "-" + id).put("status", "final").put("effectiveDateTime", date);
                ref(r, "subject", subject);
                if (kind.equals("growth")) {
                    code(r, "code", "29463-7", "Body weight");
                    quantity(r.putObject("valueQuantity"), p.path("weightKg").asDouble(), "kg");
                    if (p.hasNonNull("heightCm")) {
                        var height = r.putArray("component").addObject();
                        code(height, "code", "8302-2", "Body height");
                        quantity(height.putObject("valueQuantity"), p.path("heightCm").asDouble(), "cm");
                    }
                } else {
                    code(r, "code", text(p, "loinc", null), text(p, "type", "Demo observation"));
                    r.put("valueString", p.path("value").asText() + " " + p.path("unit").asText());
                }
            }
            case "ultrasounds" -> {
                r = resource("DiagnosticReport", "ultrasound-" + id).put("status", "final").put("effectiveDateTime", date);
                ref(r, "subject", subject);
                code(r, "code", null, text(p, "type", "Ultrasound"));
                r.put("conclusion", text(p, "findings", "Synthetic ultrasound report"));
            }
            case "deliveries", "postpartumVisits", "visits", "dental" -> {
                r = resource("Encounter", kind + "-" + id).put("status", "finished");
                r.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode").put("code", "AMB");
                ref(r, "subject", subject);
                r.putObject("period").put("start", date);
                r.putArray("type").addObject().put("text", kind.equals("deliveries") ? "Delivery" : kind);
                if (kind.equals("deliveries") && p.path("baby").hasNonNull("childId"))
                    r.putArray("extension").addObject().put("url", DEMO_NS + "newborn")
                        .putObject("valueReference").put("reference", "Patient/child-" + p.path("baby").path("childId").asText());
            }
            case "appointments" -> {
                String state = switch (p.path("status").asText()) {
                    case "COMPLETED" -> "fulfilled";
                    case "CANCELLED" -> "cancelled";
                    case "MISSED" -> "noshow";
                    default -> "booked";
                };
                String time = date + "T" + text(p, "time", "09:00") + ":00+05:30";
                r = resource("Appointment", "appointment-" + id).put("status", state)
                    .put("start", time).put("end", INSTANT.format(OffsetDateTime.parse(time).plusMinutes(30)))
                    .put("description", p.path("type").asText());
                r.putArray("participant").addObject().put("status", "accepted").putObject("actor").put("reference", subject);
                if ("fulfilled".equals(state)) {
                    result.add(r);
                    var encounter = resource("Encounter", "appointment-encounter-" + id).put("status", "finished");
                    encounter.putObject("class").put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode").put("code", "AMB");
                    ref(encounter,"subject",subject);
                    encounter.putArray("appointment").addObject().put("reference","Appointment/appointment-" + id);
                    encounter.putObject("period").put("start",time);
                    return result.add(encounter);
                }
            }
            case "medications" -> {
                r = resource("MedicationRequest", "prescription-" + id).put("status", "active").put("intent", "order");
                ref(r, "subject", subject);
                code(r, "medicationCodeableConcept", null, p.path("name").asText());
                r.put("authoredOn", text(p, "start", date));
                r.putArray("dosageInstruction").addObject().put("text", p.path("dose").asText() + " " + p.path("frequency").asText());
            }
            case "vaccines" -> {
                r = resource("Immunization", "vaccine-" + id).put("status", "completed")
                    .put("occurrenceDateTime", date).put("lotNumber", p.path("batch").asText());
                ref(r, "patient", subject);
                code(r, "vaccineCode", null, p.path("code").asText());
            }
            case "dispenses" -> {
                r = resource("MedicationDispense", "dispense-" + id)
                    .put("status", p.path("collected").asBoolean() ? "completed" : "cancelled");
                ref(r, "subject", subject);
                code(r, "medicationCodeableConcept", null, p.path("name").asText());
                r.putArray("authorizingPrescription").addObject().put("reference", "MedicationRequest/prescription-" + id);
            }
            case "supplements" -> {
                r = resource("MedicationAdministration", "supplement-" + id).put("status", "completed").put("effectiveDateTime", date);
                ref(r, "subject", subject);
                code(r, "medicationCodeableConcept", null, p.path("type").asText());
            }
            case "risks", "special" -> {
                r = resource("Condition", kind + "-" + id).put("recordedDate", date);
                ref(r, "subject", subject);
                code(r, "code", null, text(p, "description", text(p, "concern", "Care concern")));
                String workflow = p.path(kind.equals("risks") ? "status" : "condition").asText();
                r.putObject("clinicalStatus").putArray("coding").addObject()
                    .put("system","http://terminology.hl7.org/CodeSystem/condition-clinical")
                    .put("code","RESOLVED".equals(workflow) ? "resolved" : "active");
            }
            case "feeding", "assessments" -> {
                r = resource("QuestionnaireResponse", kind + "-" + id)
                    .put("status", "DRAFT".equals(p.path("status").asText()) ? "in-progress" : "completed")
                    .put("authored", date);
                ref(r, "subject", subject);
                var answers = p.path("answers");
                if (answers.isObject() && !answers.isEmpty()) {
                    var items = r.putArray("item");
                    answers.fields().forEachRemaining(answer -> items.addObject().put("linkId", answer.getKey())
                        .putArray("answer").addObject().put("valueString", answer.getValue().asText()));
                }
            }
            case "vaccineForecasts" -> {
                r = resource("ImmunizationRecommendation", "forecast-" + id)
                    .put("date",p.path("asOf").asText() + "T00:00:00+05:30");
                ref(r,"patient",subject);
                r.putArray("identifier").addObject().put("system", DEMO_NS + "immunization-policy")
                    .put("value",p.path("policyVersion").asText());
                var recommendations = r.putArray("recommendation");
                p.path("entries").forEach(dose -> {
                    var entry = recommendations.addObject();
                    var vaccine = entry.putArray("vaccineCode").addObject().put("text",dose.path("label").asText());
                    vaccine.putArray("coding").addObject().put("system",DEMO_NS + "vaccine-dose")
                        .put("code",dose.path("code").asText());
                    entry.put("doseNumberString",dose.path("dose").asText());
                    entry.putObject("forecastStatus").putArray("coding").addObject()
                        .put("system",DEMO_NS + "forecast-status").put("code",dose.path("status").asText());
                    if (dose.hasNonNull("due")) {
                        var criterion = entry.putArray("dateCriterion").addObject()
                            .put("value",dose.path("due").asText() + "T00:00:00+05:30");
                        criterion.putObject("code").put("text","Due date");
                    }
                    if (dose.hasNonNull("immunizationId"))
                        entry.putArray("supportingImmunization").addObject()
                            .put("reference","Immunization/vaccine-" + dose.path("immunizationId").asText());
                });
            }
            default -> throw ApiProblem.bad("Unknown resource type.");
        }
        return result.add(r);
    }

    private static ObjectNode resource(String type, String id) {
        return instance.objectNode().put("resourceType", type).put("id", id);
    }
    private static void ref(ObjectNode resource, String field, String ref) {
        resource.putObject(field).put("reference", ref);
    }
    private static void code(ObjectNode resource, String field, String loinc, String name) {
        var code = resource.putObject(field).put("text", name);
        if (loinc != null && !loinc.isBlank())
            code.putArray("coding").addObject().put("system", "http://loinc.org").put("code", loinc);
    }
    private static void quantity(ObjectNode field, double value, String unit) {
        field.put("value", value).put("unit", unit).put("code", unit).put("system", "http://unitsofmeasure.org");
    }
    private static String text(JsonNode payload, String field, String alternative) {
        return payload.hasNonNull(field) ? payload.get(field).asText() : alternative;
    }
}
