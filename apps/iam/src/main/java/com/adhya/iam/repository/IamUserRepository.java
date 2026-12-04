package com.adhya.iam.repository;

import com.adhya.iam.domain.IamUser;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamUserRepository extends JpaRepository<IamUser, UUID> {
    Optional<IamUser> findByUsernameIgnoreCase(String username);
    Optional<IamUser> findByEmailIgnoreCase(String email);
}
