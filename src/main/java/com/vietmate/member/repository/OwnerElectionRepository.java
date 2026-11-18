package com.vietmate.member.repository;

import com.vietmate.member.entity.OwnerElection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OwnerElectionRepository extends JpaRepository<OwnerElection, Long> {

    Optional<OwnerElection> findFirstByTripIdAndStatus(Long tripId, OwnerElection.Status status);

    List<OwnerElection> findByStatus(OwnerElection.Status status);
}
