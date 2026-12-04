package com.adhya.iam.repository;

import com.adhya.iam.domain.IamAuditEvent;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamAuditEventRepository extends JpaRepository<IamAuditEvent, UUID> {
}
