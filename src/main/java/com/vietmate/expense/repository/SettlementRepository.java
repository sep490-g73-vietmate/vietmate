package com.vietmate.expense.repository;

import com.vietmate.expense.entity.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    List<Settlement> findByTripIdOrderBySentAtDesc(Long tripId);

    Optional<Settlement> findByIdAndTripId(Long id, Long tripId);

}
