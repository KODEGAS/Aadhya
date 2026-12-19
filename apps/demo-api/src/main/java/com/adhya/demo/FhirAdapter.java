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
            "Condition", "QuestionnaireResponse", "Appointment", "Organization")))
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
        return fetch("/Patient/mother-" + id + (everything ? "/$everything" : ""));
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
                r.putArray("type").addObject().put("text", switch (kind) {
                    case "deliveries" -> "Delivery";
                    case "postpartumVisits" -> "Postpartum visit";
                    default -> kind;
                });
                if (kind.equals("postpartumVisits"))
                    r.putArray("episodeOfCare").addObject().put("reference", "EpisodeOfCare/pregnancy-" + p.path("pregnancyId").asText());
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
                code(r, "code", null, text(p, "description", text(p, "concern", "Demo concern")));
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
