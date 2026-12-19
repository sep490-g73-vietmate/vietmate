package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.DiscoveryViews;
import org.springframework.data.domain.Page;

import java.time.LocalDate;
import java.util.List;

/**
 * Public trips (FE-05): list with filters (SCR-20), details (SCR-23), favourites (SCR-21) and comparison (SCR-22).
 * Only trips that are published and UPCOMING are public; a private trip is answered with 404, never shown.
 */
public interface PublicTripService {

    int MAX_COMPARE = 3;

    /** @param viewerId null for a guest (no match score, no favourites) */
    Page<DiscoveryViews.TripCard> search(DiscoveryViews.Filter filter, int page, Long viewerId);

    /** @throws com.vietmate.common.exception.NotFoundException when the trip is not public */
    DiscoveryViews.TripDetail detail(Long tripId, Long viewerId);

    /** 2 – 3 public trips side by side; ids that are not public are left out. */
    List<DiscoveryViews.TripCard> compare(List<Long> tripIds, Long viewerId);

    List<DiscoveryViews.TripCard> favorites(Long userId);

    /** Adds the trip to the favourites, or removes it when it is already there. Returns true when it is now a favourite. */
    boolean toggleFavorite(Long tripId, Long userId);
    /**
     * JOB-04 (UC047): published trips with a start date on or before {@code today} are unpublished, one transaction per
     * batch. Their PENDING join requests are expired by JOB-02.
     *
     * @return how many trips were unpublished
     */
    int unpublishStarted(LocalDate today);
}
