package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.CareOpsContract.*;
import com.adhya.demo.ClinicalRecords.Record;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
@Profile("clinical")
class RemoteOperations implements Operations {
    private static final ParameterizedTypeReference<List<Map<String,Object>>> ROWS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String,String>> ACKS = new ParameterizedTypeReference<>() {};
    private final RestClient ops;

    RemoteOperations(@Value("${adhya.care-operations-url}") String url, CareOpsTrust trust) {
        ops = trust.client(url);
    }

    @Override public void seedAlert(JsonNode item) { post("/alerts/seed",item); }
    @Override public List<Map<String,Object>> alerts(Actor actor) { return post("/alerts/query",actor,ROWS); }
    @Override public void acknowledgeAlert(String id, Actor actor, String requestId) {
        post("/alerts/acknowledge",new AlertAck(id,actor,requestId));
    }
    @Override public void acknowledgeReminder(String key, Record subject, Actor actor, String requestId) {
        post("/reminders/acknowledge",new ReminderAck(key,new Subject(subject),actor,requestId));
    }
    @Override public void deliverReminders(List<CareCalendar.Reminder> reminders, Actor actor) {
        post("/reminders/delivered",new ReminderDelivery(reminders,actor));
    }
    @Override public Map<String,String> reminderAcks(List<String> ids) {
        return ids.isEmpty() ? Map.of() : post("/reminders/acknowledgments",ids,ACKS);
    }
    @Override public boolean collected(String prescription) {
        try {
            return Boolean.TRUE.equals(ops.get().uri("/internal/care-ops/collections/{id}",prescription)
                .retrieve().body(Boolean.class));
        } catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }
    @Override public void seedCollection(String prescription, String patient, boolean collected) {
        post("/collections/seed",new CollectionUpdate(new Subject("medications",prescription,patient),collected,null,null));
    }
    @Override public void collect(Record prescription, boolean collected, Actor actor, String requestId) {
        post("/collections",new CollectionUpdate(new Subject(prescription),collected,actor,requestId));
    }
    @Override public int processedEvents() { return get("/metrics/processed",new ParameterizedTypeReference<Integer>() {}); }
    @Override public List<Map<String,Object>> auditLog() { return get("/audit",ROWS); }

    private <T> T get(String path, ParameterizedTypeReference<T> type) {
        try { return ops.get().uri("/internal/care-ops" + path).retrieve().body(type); }
        catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }

    private void post(String path, Object input) {
        post(path,input,new ParameterizedTypeReference<Void>() {});
    }

    private <T> T post(String path, Object input, ParameterizedTypeReference<T> type) {
        try { return ops.post().uri("/internal/care-ops" + path).body(input).retrieve().body(type); }
        catch (RestClientException error) { throw CareOpsContract.failure(error); }
    }
}
