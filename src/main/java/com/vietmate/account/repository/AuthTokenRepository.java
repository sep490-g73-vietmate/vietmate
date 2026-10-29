package com.vietmate.account.repository;

import com.vietmate.account.entity.AuthToken;
import com.vietmate.account.entity.TokenType;
import com.vietmate.account.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHash(String tokenHash);
    Optional<AuthToken> findByUserIdAndType(Long userId, TokenType type);
    List<AuthToken> findByUserAndType(User user, TokenType type);
    List<AuthToken> findByUserAndTypeAndUsedAtIsNull(User user, TokenType type);
    long countByUserAndTypeAndCreatedAtAfter(User user, TokenType type, LocalDateTime after);

    /** JOB-05: removes verification codes and reset links that expired before the given time. */
    long deleteByExpiresAtBefore(LocalDateTime time);
}
