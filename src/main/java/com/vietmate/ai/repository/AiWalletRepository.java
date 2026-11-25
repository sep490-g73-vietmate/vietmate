package com.vietmate.ai.repository;

import com.vietmate.ai.entity.AiWallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AiWalletRepository extends JpaRepository<AiWallet, Long> {

    Optional<AiWallet> findByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from AiWallet w where w.userId = :userId")
    Optional<AiWallet> findByUserIdForUpdate(@Param("userId") Long userId);
}
