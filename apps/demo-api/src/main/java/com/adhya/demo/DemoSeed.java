package com.adhya.demo;

import static com.adhya.demo.ClinicalRecords.SYSTEM;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

@Component
@Profile("!care-operations")
class DemoSeed implements ApplicationRunner {
    static final List<String> CHILD_RECORDS = List.of("growth","vaccines","visits","feeding","supplements",
        "assessments","dental","risks","special");
    private final ClinicalRecords records;
    private final Operations operations;
    private final FhirAdapter fhir;
    private final ObjectMapper json;
    private final Path seedPath;
    private JsonNode seed;

    DemoSeed(ClinicalRecords records, Operations operations, FhirAdapter fhir, ObjectMapper json,
             @Value("${adhya.seed-file}") String seedPath) {
        this.records = records;
        this.operations = operations;
        this.fhir = fhir;
        this.json = json;
        this.seedPath = seedPath.isBlank() ? null : Path.of(seedPath);
    }

    @Override
    public void run(ApplicationArguments args) throws java.io.IOException {
        fhir.verify();
        if (seedPath == null) return;
        seed = json.readTree(seedPath.toFile());
        if (!seed.path("clinical").path("mothers").isArray()) throw new IllegalStateException("Invalid demo seed.");
        for (String kind : List.of("clinics","mothers","pregnancies","children","observations","ultrasounds",
            "deliveries","postpartumVisits","appointments","medications"))
            seed.path("clinical").path(kind).forEach(row -> write(kind, row));
        for (String kind : CHILD_RECORDS) seed.path("clinical").path(kind).forEach(row -> write(kind, row));
        seed.path("alerts").forEach(operations::seedAlert);
    }

    private void write(String kind, JsonNode row) {
        ObjectNode value = row.deepCopy();
        String id = value.path("id").asText();
        if (id.isBlank() || records.find(kind,id) != null) return;
        String child = kind.equals("children") || CHILD_RECORDS.contains(kind) ? value.path("childId").asText() : null;
        String patient = switch (kind) {
            case "clinics" -> "";
            case "mothers" -> id;
            case "pregnancies", "children" -> value.path("motherId").asText();
            case "observations","ultrasounds","deliveries","postpartumVisits" ->
                records.require("pregnancies", value.path("pregnancyId").asText()).mother();
            case "appointments","medications" -> value.path("patientId").asText();
            default -> records.require("children", child).mother();
        };
        if (kind.equals("medications")) {
            operations.seedCollection(id, patient, value.path("collected").asBoolean());
            value.remove("collected");
        }
        var entry = new ClinicalRecords.Record(kind,id,patient,child,value,1);
        records.save(UUID.nameUUIDFromBytes(("seed|" + kind + "|" + id).getBytes(StandardCharsets.UTF_8)),
            entry,SYSTEM,"CREATE",value,false);
    }

    JsonNode registrations() { return seed == null ? com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode() : seed.path("registrationsByMonth"); }
}
