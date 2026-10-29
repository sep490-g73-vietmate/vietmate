package com.vietmate.expense.repository;

import com.vietmate.expense.entity.PaymentStatus;
import com.vietmate.expense.entity.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    List<Settlement> findByTripIdOrderBySentAtDesc(Long tripId);

    Optional<Settlement> findByIdAndTripId(Long id, Long tripId);

    /** GBR-23: an expense recorded before a confirmed settlement is locked. */
    boolean existsByTripIdAndStatusAndConfirmedAtAfter(Long tripId, PaymentStatus status, LocalDateTime time);
}
