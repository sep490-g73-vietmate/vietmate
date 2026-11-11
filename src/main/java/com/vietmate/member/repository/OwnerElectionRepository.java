package com.vietmate.member.repository;

import com.vietmate.member.entity.OwnerElection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface OwnerElectionRepository extends JpaRepository<OwnerElection, Long> {

    /** JOB-07: every OPEN election; each one is then checked (deadline, all votes in, tie window) in its own transaction. */
    @Query("select e.id from OwnerElection e where e.status = com.vietmate.member.entity.OwnerElectionStatus.OPEN order by e.id")
    List<Long> findOpenIds();
}
