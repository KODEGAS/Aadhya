package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.adhya.demo.CareOpsContract.PatientScope;
import com.adhya.demo.CareOpsContract.RecordScope;
import com.adhya.demo.ClinicalRecords.Record;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("clinical")
@RequestMapping("/internal/clinical-ops")
class ClinicalOpsBridge {
    private static final Set<String> PROJECTION_TYPES = Set.of("mothers","appointments","observations");
    private final CareOpsTrust trust;
    private final ClinicalRecords records;

    ClinicalOpsBridge(CareOpsTrust trust, ClinicalRecords records) {
        this.trust = trust;
        this.records = records;
    }

    @GetMapping("/projection/{kind}/{id}")
    Record projection(@PathVariable String kind, @PathVariable String id, HttpServletRequest request) {
        trust.require(request);
        if (!PROJECTION_TYPES.contains(kind)) throw ApiProblem.absent();
        Record record = records.require(kind,id);
        var fields = instance.objectNode();
        for (String field : Set.of("name","flag","status","date")) {
            if (record.data().hasNonNull(field)) fields.set(field,record.data().get(field));
        }
        return new Record(record.kind(),record.id(),record.mother(),record.child(),fields,record.version());
    }

    @PostMapping("/scope/patient")
    boolean patient(@RequestBody PatientScope input, HttpServletRequest request) {
        trust.require(request);
        return records.canRead(input.actor(),input.patient());
    }

    @PostMapping("/scope/record")
    void scope(@RequestBody RecordScope input, HttpServletRequest request) {
        trust.require(request);
        var subject = input.subject();
        records.access(input.actor(),records.require(subject.kind(),subject.id()),input.action(),input.requestId());
    }
}
