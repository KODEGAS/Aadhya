package com.adhya.iam.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "iam_audit_events")
public class IamAuditEvent {
    @Id private UUID id;
    @Column(name = "actor_user_id") private UUID actorUserId;
    @Column(name = "event_type", nullable = false, length = 100) private String eventType;
    @Column(nullable = false, length = 32) private String outcome;
    @Column(name = "target_type", length = 80) private String targetType;
    @Column(name = "target_id", length = 128) private String targetId;
    @Column(name = "request_id", length = 128) private String requestId;
    @Column(name = "ip_address", columnDefinition = "inet") private String ipAddress;
    @Column(name = "user_agent", length = 512) private String userAgent;
    @Column(name = "occurred_at", nullable = false) private Instant occurredAt;
    @Column(nullable = false, columnDefinition = "jsonb") private String metadata;
    protected IamAuditEvent() {}
    public UUID getId() { return id; }
    public UUID getActorUserId() { return actorUserId; }
    public String getEventType() { return eventType; }
    public String getOutcome() { return outcome; }
    public Instant getOccurredAt() { return occurredAt; }
}
