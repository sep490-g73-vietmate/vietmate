package com.vietmate.ai.repository;

import com.vietmate.ai.entity.AiCoinTransaction;
import com.vietmate.ai.entity.AiCoinTxType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface AiCoinTransactionRepository extends JpaRepository<AiCoinTransaction, Long> {

    boolean existsByIdempotencyKey(String idempotencyKey);

    List<AiCoinTransaction> findTop50ByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    long countByUserIdAndTypeAndCreatedAtBetween(
            Long userId, AiCoinTxType type, LocalDateTime from, LocalDateTime to);

    @Query("select coalesce(sum(t.amount), 0) from AiCoinTransaction t "
         + "where t.userId = :userId and t.tripId = :tripId and t.type = :type")
    int sumAmountByUserTripAndType(
            @Param("userId") Long userId,
            @Param("tripId") Long tripId,
            @Param("type") AiCoinTxType type);
}
