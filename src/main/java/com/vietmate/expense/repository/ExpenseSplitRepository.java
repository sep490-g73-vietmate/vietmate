package com.vietmate.expense.repository;

import com.vietmate.expense.entity.ExpenseSplit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, Long> {

    List<ExpenseSplit> findByTripIdOrderByRoundNoDesc(Long tripId);

    Optional<ExpenseSplit> findByIdAndTripId(Long id, Long tripId);

    Optional<ExpenseSplit> findTopByTripIdOrderByRoundNoDesc(Long tripId);
}
