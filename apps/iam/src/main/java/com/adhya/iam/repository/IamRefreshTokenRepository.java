package com.adhya.iam.repository;

import com.adhya.iam.domain.IamRefreshToken;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamRefreshTokenRepository extends JpaRepository<IamRefreshToken, UUID> {
    Optional<IamRefreshToken> findByTokenHash(String tokenHash);
}
