package com.vietmate.repository;

import com.vietmate.entity.AuthToken;
import com.vietmate.entity.TokenType;
import com.vietmate.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {
    Optional<AuthToken> findByTokenHash(String tokenHash);
    Optional<AuthToken> findByUserIdAndType(Long userId, TokenType type);
    List<AuthToken> findByUserAndType(User user, TokenType type);
}
