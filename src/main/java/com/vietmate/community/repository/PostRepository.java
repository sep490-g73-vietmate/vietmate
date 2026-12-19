package com.vietmate.community.repository;

import com.vietmate.community.entity.Post;
import com.vietmate.community.entity.PostStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PostRepository extends JpaRepository<Post, Long> {

    /**
     * Retrieves visible posts for a trip ordered newest first (UC081, DR-19).
     */
    List<Post> findByTripIdAndStatusOrderByCreatedAtDescIdDesc(Long tripId, PostStatus status);

    /**
     * Finds a post belonging to a specific trip.
     */
    Optional<Post> findByIdAndTripId(Long id, Long tripId);
}

