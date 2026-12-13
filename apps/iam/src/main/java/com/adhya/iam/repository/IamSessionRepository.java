package com.adhya.iam.repository;

import com.adhya.iam.domain.IamSession;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamSessionRepository extends JpaRepository<IamSession, UUID> {
    List<IamSession> findAllByUserIdOrderByCreatedAtDesc(UUID userId);
}
