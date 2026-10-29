package com.vietmate.account.repository;

import com.vietmate.account.entity.IdVerification;
import com.vietmate.account.entity.IdVerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface IdVerificationRepository extends JpaRepository<IdVerification, Long> {
    Optional<IdVerification> findTopByUserIdOrderByCreatedAtDesc(Long userId);
    boolean existsByUserIdAndStatus(Long userId, IdVerificationStatus status);
}

