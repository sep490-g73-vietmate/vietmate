package com.vietmate.history.repository;

import com.vietmate.history.entity.CompanionReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface CompanionReviewRepository extends JpaRepository<CompanionReview, Long> {

    @Query("SELECT AVG(cr.rating) FROM CompanionReview cr WHERE cr.revieweeId = :userId")
    Double getAverageRatingForUser(@Param("userId") Long userId);

    @Query("SELECT COUNT(cr) FROM CompanionReview cr WHERE cr.revieweeId = :userId")
    Long countReviewsForUser(@Param("userId") Long userId);
}
