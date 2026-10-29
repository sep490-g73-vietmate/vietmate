package com.vietmate.expense.repository;

import com.vietmate.expense.entity.Expense;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @EntityGraph(attributePaths = "shares")
    List<Expense> findByTripIdOrderByExpenseDateDescIdDesc(Long tripId);

    @EntityGraph(attributePaths = "shares")
    Optional<Expense> findByIdAndTripId(Long id, Long tripId);
}
