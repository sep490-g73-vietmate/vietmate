package com.vietmate.expense.repository;

import com.vietmate.expense.entity.Expense;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    @EntityGraph(attributePaths = "shares")
    List<Expense> findByTripIdOrderByExpenseDateDescIdDesc(Long tripId);

    @EntityGraph(attributePaths = "shares")
    Optional<Expense> findByIdAndTripId(Long id, Long tripId);

    /**
     * UC165 (BR-42, BR-43): puts the given open expenses into a closed round. Only rows that are still open are
     * changed, so a smaller count than asked means another transaction closed or deleted some of them (MSG92).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Expense e set e.splitId = :splitId where e.tripId = :tripId and e.splitId is null and e.id in :ids")
    int assignToSplit(@Param("splitId") Long splitId, @Param("tripId") Long tripId, @Param("ids") Collection<Long> ids);
}
