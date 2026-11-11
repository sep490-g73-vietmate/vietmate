package com.vietmate.groupplan.repository;

import com.vietmate.groupplan.entity.ChecklistItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, Long> {

    /** In the order they were added (UC091). */
    List<ChecklistItem> findByTripIdOrderByCreatedAtAscIdAsc(Long tripId);

    Optional<ChecklistItem> findByIdAndTripId(Long id, Long tripId);
}
