package com.vietmate.member.repository;

import com.vietmate.member.entity.OwnerElectionVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OwnerElectionVoteRepository extends JpaRepository<OwnerElectionVote, Long> {

    List<OwnerElectionVote> findByElectionId(Long electionId);

    Optional<OwnerElectionVote> findByElectionIdAndVoterId(Long electionId, Long voterId);
}
