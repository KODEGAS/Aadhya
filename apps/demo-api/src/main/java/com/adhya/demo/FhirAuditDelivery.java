package com.adhya.demo;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.DemoConfig.Store;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class FhirAuditDelivery {
    private final List<Store> stores;
    private final FhirAdapter fhir;
    private final ObjectMapper json;

    FhirAuditDelivery(List<Store> stores, FhirAdapter fhir, ObjectMapper json) {
        this.stores = stores;
        this.fhir = fhir;
        this.json = json;
    }

    static void enqueue(Store store, UUID id, String service, Actor actor, String action,
                        String resource, String outcome, String requestId) {
        var event = FhirAdapter.auditEvent(id, service, actor, action, resource, outcome, requestId);
        FhirAdapter.tagCommand(event, id);
        store.db().sql("INSERT INTO fhir_audit_outbox(id,payload) VALUES(?,?::jsonb)")
            .params(id, event.toString()).update();
    }

    @Scheduled(fixedDelay = 3000)
    void deliver() {
        for (Store store : stores) {
            var pending = store.db().sql("""
                SELECT id,payload,attempts FROM fhir_audit_outbox
                WHERE published_at IS NULL AND failed_at IS NULL AND retry_at<=now()
                ORDER BY retry_at,id LIMIT 12
                """).query((rs, row) -> new Event(rs.getObject("id", UUID.class),
                    rs.getString("payload"), rs.getInt("attempts"))).list();
            for (Event event : pending) {
                try {
                    JsonNode resource = json.readTree(event.payload());
                    var resources = instance.arrayNode().add(resource);
                    if (event.attempts() == 0 || !fhir.confirmed(resources, event.id().toString()))
                        fhir.write(resources);
                    store.db().sql("UPDATE fhir_audit_outbox SET published_at=now() WHERE id=?")
                        .param(event.id()).update();
                } catch (Exception failure) {
                    store.db().sql("""
                        UPDATE fhir_audit_outbox SET attempts=attempts+1,retry_at=now()+interval '20 seconds',
                            failed_at=CASE WHEN attempts>=9 THEN now() ELSE NULL END WHERE id=?
                        """).param(event.id()).update();
                    LoggerFactory.getLogger(getClass()).warn("FHIR audit delivery deferred for {}", event.id());
                    break;
                }
            }
        }
    }

    private record Event(UUID id, String payload, int attempts) {}
}
