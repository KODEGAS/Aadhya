package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.CareOpsContract.*;
import com.adhya.demo.ClinicalRecords.Record;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.HttpClientErrorException;

@Component
@Profile("care-operations")
class RemoteClinicalSource implements ClinicalSource {
    private final RestClient clinical;

    RemoteClinicalSource(@Value("${adhya.clinical-url}") String url, CareOpsTrust trust) {
        clinical = trust.client(url);
    }

    @Override public Record find(String kind, String id) {
        try {
            return clinical.get().uri("/internal/clinical-ops/projection/{kind}/{id}",kind,id).retrieve().body(Record.class);
        } catch (HttpClientErrorException.NotFound missing) {
            return null;
        } catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }

    @Override public Record require(String kind, String id) {
        Record record = find(kind,id);
        if (record == null) throw ApiProblem.absent();
        return record;
    }

    @Override public boolean canRead(Actor actor, String patient) {
        try {
            return Boolean.TRUE.equals(clinical.post().uri("/internal/clinical-ops/scope/patient")
                .body(new PatientScope(actor,patient)).retrieve().body(Boolean.class));
        } catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }

    @Override public void access(Actor actor, Record record, String action, String requestId) {
        try {
            clinical.post().uri("/internal/clinical-ops/scope/record")
                .body(new RecordScope(new Subject(record),actor,action,requestId)).retrieve().toBodilessEntity();
        } catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }
}
