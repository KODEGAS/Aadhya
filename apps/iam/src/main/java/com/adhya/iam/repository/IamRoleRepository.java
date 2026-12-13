package com.adhya.iam.repository;

import com.adhya.iam.domain.IamRole;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamRoleRepository extends JpaRepository<IamRole, UUID> {
    Optional<IamRole> findByCode(String code);
}
