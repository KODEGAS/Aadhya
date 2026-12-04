package com.adhya.iam.service;

import com.adhya.iam.domain.IamAuditEvent;
import com.adhya.iam.repository.IamAuditEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditEventService {
    private final IamAuditEventRepository repository;
    private final ObjectMapper objectMapper;

    public AuditEventService(IamAuditEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(UUID actorId, String eventType, String outcome, String targetType,
                       String targetId, String requestId, String ipAddress,
                       String userAgent, Map<String, String> safeMetadata) {
        try {
            String metadataJson = objectMapper.writeValueAsString(
                safeMetadata == null ? Map.of() : safeMetadata);
            repository.save(new IamAuditEvent(actorId, eventType, outcome, targetType,
                targetId, requestId, ipAddress, userAgent, metadataJson));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Audit metadata could not be serialized", exception);
        }
    }
}
