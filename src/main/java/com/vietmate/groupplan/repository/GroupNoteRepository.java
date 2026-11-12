package com.vietmate.groupplan.repository;

import com.vietmate.groupplan.entity.GroupNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroupNoteRepository extends JpaRepository<GroupNote, Long> {

    /** Most recently updated first (UC077). */
    List<GroupNote> findByTripIdOrderByUpdatedAtDescIdDesc(Long tripId);

    Optional<GroupNote> findByIdAndTripId(Long id, Long tripId);
}
