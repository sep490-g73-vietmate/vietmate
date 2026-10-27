package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TransportForm;

import java.util.List;

/**
 * UC12 Manage My Itineraries and UC13 Manage Transport Details.
 * Members view a trip's itinerary; only the Trip Owner changes it (GBR-02, DR-07), never after the trip is COMPLETED (DR-24).
 */
public interface ItineraryService {

    enum Direction { UP, DOWN }

    List<ItinerarySummary> listMine(Long userId);

    /** Creates a DRAFT itinerary with one day per date (DR-08, DR-52) and makes the user its Trip Owner (DR-05). */
    Long create(Long userId, ItineraryForm form);

    ItineraryView view(Long tripId, Long userId);

    ItineraryForm editForm(Long tripId, Long userId);

    /** Changes the basic information; days are added or removed with the dates, a removed day must be empty. */
    void update(Long tripId, Long userId, ItineraryForm form);

    /** Deletes an itinerary or trip that has no other ACTIVE member (DR-20). */
    void delete(Long tripId, Long userId);

    Long addActivity(Long tripId, Long dayId, Long userId, ActivityForm form);

    ActivityForm activityForm(Long tripId, Long activityId, Long userId);

    void updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form);

    void deleteActivity(Long tripId, Long activityId, Long userId);

    /** Moves an activity one place up or down in its day; the times then follow the new order (GBR-20). */
    void moveActivity(Long tripId, Long activityId, Long userId, Direction direction);

    /** Locks or unlocks an activity (DR-10). */
    void toggleLock(Long tripId, Long activityId, Long userId);

    void saveTransport(Long tripId, Long activityId, Long userId, TransportForm form);

    void deleteTransport(Long tripId, Long activityId, Long userId);
}
