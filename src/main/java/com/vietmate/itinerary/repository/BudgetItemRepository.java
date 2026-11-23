package com.vietmate.itinerary.repository;

import com.vietmate.itinerary.entity.BudgetItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BudgetItemRepository extends JpaRepository<BudgetItem, Long> {

    List<BudgetItem> findByTripId(Long tripId);
}
