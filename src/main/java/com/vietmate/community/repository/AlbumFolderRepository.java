package com.vietmate.community.repository;

import com.vietmate.community.entity.AlbumFolder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AlbumFolderRepository extends JpaRepository<AlbumFolder, Long> {

    /**
     * Finds all folders for a trip, default folder first, then sorted by creation date.
     */
    List<AlbumFolder> findByTripIdOrderByIsDefaultDescCreatedAtAscIdAsc(Long tripId);

    /**
     * Finds the default system folder ("Chung") of a trip.
     */
    Optional<AlbumFolder> findByTripIdAndIsDefaultTrue(Long tripId);

    /**
     * Finds a folder by trip ID and folder name.
     */
    Optional<AlbumFolder> findByTripIdAndName(Long tripId, String name);

    /**
     * Checks if a folder name exists in a trip.
     */
    boolean existsByTripIdAndName(Long tripId, String name);

    /**
     * Finds a specific folder belonging to a trip.
     */
    Optional<AlbumFolder> findByIdAndTripId(Long id, Long tripId);
}
