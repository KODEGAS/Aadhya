package com.adhya.iam.repository;

import com.adhya.iam.domain.IamPermission;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamPermissionRepository extends JpaRepository<IamPermission, UUID> {
    Optional<IamPermission> findByCode(String code);
}
