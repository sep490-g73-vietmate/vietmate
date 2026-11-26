package com.vietmate.community.repository;

import com.vietmate.community.entity.Photo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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
     * Retrieves photos in a specific folder of a trip, ordered newest first.
     */
    List<Photo> findByTripIdAndFolderIdOrderByCreatedAtDescIdDesc(Long tripId, Long folderId);

    /**
     * Counts photos in a specific folder.
     */
    long countByTripIdAndFolderId(Long tripId, Long folderId);

    /**
     * Retrieves photos without a folder assigned (assigned to default folder).
     */
    List<Photo> findByTripIdAndFolderIdIsNullOrderByCreatedAtDescIdDesc(Long tripId);

    /**
     * Counts photos without a folder.
     */
    long countByTripIdAndFolderIdIsNull(Long tripId);

    /**
     * Moves all photos from a source folder to a target folder (used when deleting a folder).
     */
    @Modifying
    @Query("UPDATE Photo p SET p.folderId = :targetFolderId WHERE p.tripId = :tripId AND p.folderId = :sourceFolderId")
    int movePhotosToFolder(@Param("tripId") Long tripId,
                           @Param("sourceFolderId") Long sourceFolderId,
                           @Param("targetFolderId") Long targetFolderId);

    /**
     * Assigns legacy photos with null folder_id to the default folder.
     */
    @Modifying
    @Query("UPDATE Photo p SET p.folderId = :targetFolderId WHERE p.tripId = :tripId AND p.folderId IS NULL")
    int assignNullFolderPhotos(@Param("tripId") Long tripId,
                               @Param("targetFolderId") Long targetFolderId);

    /**
     * Finds a photo belonging to a specific trip.
     */
    Optional<Photo> findByIdAndTripId(Long id, Long tripId);

    /**
     * Deletes all photos attached to a specific post (UC084).
     */
    void deleteByPostId(Long postId);
}

