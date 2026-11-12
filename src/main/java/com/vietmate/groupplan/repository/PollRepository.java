package com.vietmate.groupplan.repository;

import com.vietmate.groupplan.entity.Poll;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PollRepository extends JpaRepository<Poll, Long> {

    @EntityGraph(attributePaths = "options")
    List<Poll> findByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    /**
     * Locks the poll row so that votes, edits, closing and deleting of one poll run one after the other
     * (a vote cannot slip in while the question is edited or the poll is closed).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Poll p where p.id = :id and p.tripId = :tripId")
    Optional<Poll> findForUpdate(@Param("id") Long id, @Param("tripId") Long tripId);
}
