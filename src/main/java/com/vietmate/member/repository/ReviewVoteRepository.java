package com.vietmate.member.repository;

import com.vietmate.member.entity.ReviewVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReviewVoteRepository extends JpaRepository<ReviewVote, Long> {

    List<ReviewVote> findByReviewId(Long reviewId);

    Optional<ReviewVote> findByReviewIdAndVoterId(Long reviewId, Long voterId);
}
