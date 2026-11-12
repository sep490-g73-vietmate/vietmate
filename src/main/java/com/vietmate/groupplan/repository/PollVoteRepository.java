package com.vietmate.groupplan.repository;

import com.vietmate.groupplan.entity.PollVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PollVoteRepository extends JpaRepository<PollVote, Long> {

    List<PollVote> findByPollIdIn(Collection<Long> pollIds);

    Optional<PollVote> findByPollIdAndUserId(Long pollId, Long userId);

    boolean existsByPollId(Long pollId);
}
