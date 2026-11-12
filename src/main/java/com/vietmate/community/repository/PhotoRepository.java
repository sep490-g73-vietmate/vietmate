package com.vietmate.community.repository;

import com.vietmate.community.entity.Photo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PhotoRepository extends JpaRepository<Photo, Long> {

    /**
     * Retrieves photos attached to a collection of posts ordered by upload order.
     */
    List<Photo> findByPostIdInOrderByCreatedAtAscIdAsc(Collection<Long> postIds);

    /**
     * Retrieves photos attached to a specific post.
     */
    List<Photo> findByPostIdOrderByCreatedAtAscIdAsc(Long postId);

    /**
     * Retrieves all photos belonging to a trip (album view UC088), ordered newest first.
     */
    List<Photo> findByTripIdOrderByCreatedAtDescIdDesc(Long tripId);

    /**
     * Counts all photos in a trip album.
     */
    long countByTripId(Long tripId);

    /**
     * Finds a photo belonging to a specific trip.
     */
    Optional<Photo> findByIdAndTripId(Long id, Long tripId);

    /**
     * Deletes all photos attached to a specific post (UC084).
     */
    void deleteByPostId(Long postId);
}

