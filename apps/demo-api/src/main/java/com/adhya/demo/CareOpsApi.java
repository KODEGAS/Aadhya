package com.adhya.demo;

import com.adhya.demo.ActorContext.Actor;
import com.adhya.demo.CareOpsContract.*;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("care-operations")
@RequestMapping("/internal/care-ops")
class CareOpsApi {
    private final CareOpsTrust trust;
    private final CareOperations ops;

    CareOpsApi(CareOpsTrust trust, CareOperations ops) {
        this.trust = trust;
        this.ops = ops;
    }

    @PostMapping("/alerts/query")
    List<Map<String,Object>> alerts(@RequestBody Actor actor, HttpServletRequest request) {
        trust.require(request);
        return ops.alerts(actor);
    }

    @PostMapping("/alerts/acknowledge")
    void acknowledgeAlert(@RequestBody AlertAck input, HttpServletRequest request) {
        trust.require(request);
        ops.acknowledgeAlert(input.id(),input.actor(),input.requestId());
    }

    @PostMapping("/alerts/seed")
    void seedAlert(@RequestBody JsonNode input, HttpServletRequest request) {
        trust.require(request);
        ops.seedAlert(input);
    }

    @PostMapping("/reminders/acknowledgments")
    Map<String,String> reminders(@RequestBody List<String> ids, HttpServletRequest request) {
        trust.require(request);
        return ops.reminderAcks(ids);
    }

    @PostMapping("/reminders/acknowledge")
    void acknowledgeReminder(@RequestBody ReminderAck input, HttpServletRequest request) {
        trust.require(request);
        ops.acknowledgeReminder(input.key(),input.subject().reference(),input.actor(),input.requestId());
    }

    @PostMapping("/reminders/delivered")
    void deliver(@RequestBody ReminderDelivery input, HttpServletRequest request) {
        trust.require(request);
        ops.deliverReminders(input.reminders(),input.actor());
    }

    @GetMapping("/collections/{id}")
    boolean collected(@PathVariable String id, HttpServletRequest request) {
        trust.require(request);
        return ops.collected(id);
    }

    @PostMapping("/collections")
    void collect(@RequestBody CollectionUpdate input, HttpServletRequest request) {
        trust.require(request);
        ops.collect(input.subject().reference(),input.collected(),input.actor(),input.requestId());
    }

    @PostMapping("/collections/seed")
    void seedCollection(@RequestBody CollectionUpdate input, HttpServletRequest request) {
        trust.require(request);
        ops.seedCollection(input.subject().id(),input.subject().patient(),input.collected());
    }

    @GetMapping("/audit")
    List<Map<String,Object>> audit(HttpServletRequest request) {
        trust.require(request);
        return ops.auditLog();
    }

    @GetMapping("/metrics/processed")
    int processed(HttpServletRequest request) {
        trust.require(request);
        return ops.processedEvents();
    }
}
