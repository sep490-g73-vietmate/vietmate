package com.vietmate.member.service;

import com.vietmate.member.entity.TripCriteria;

import java.util.Optional;

/** Companion criteria of a published trip (table trip_criteria). */
public interface TripCriteriaService {

    Optional<TripCriteria> find(Long tripId);

    /** The row of the trip, new if it has none yet; the caller fills it in and calls {@link #save}. */
    TripCriteria findOrNew(Long tripId);

    TripCriteria save(TripCriteria criteria);
}
