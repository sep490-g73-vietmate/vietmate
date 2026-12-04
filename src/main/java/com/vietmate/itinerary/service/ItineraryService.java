package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.ActivityForm;
import com.vietmate.itinerary.dto.ItineraryForm;
import com.vietmate.itinerary.dto.ItinerarySummary;
import com.vietmate.itinerary.dto.ItineraryView;
import com.vietmate.itinerary.dto.TransportFile;
import com.vietmate.itinerary.dto.TransportForm;
import com.vietmate.itinerary.dto.TimeChange;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TransportFileKind;
import org.springframework.web.multipart.MultipartFile;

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

    /** Deletes an itinerary or trip that is not published and has no other ACTIVE member (UC030, DR-20), with its transport files. */
    void delete(Long tripId, Long userId);

    Long addActivity(Long tripId, Long dayId, Long userId, ActivityForm form);


    ActivityForm activityForm(Long tripId, Long activityId, Long userId);

    void updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form);

    /**
     * Overflow resolution policy when cascading or shifting activities pushes a stop past the end of the day (23:55).
     * <ul>
     *   <li>{@link #REJECT}: refuse the edit and return structured choices instead of clamping at 23:55 and causing overlap.</li>
     *   <li>{@link #SHORTEN_DURATION}: shorten visit durations (down to >= 20m) so all stops fit cleanly before 23:55 without overlap.</li>
     *   <li>{@link #MOVE_NEXT_DAY}: move activities that no longer fit in the current day to the start of the next day.</li>
     *   <li>{@link #DROP_OVERFLOW}: remove unlocked activities that cannot fit before 23:55.</li>
     * </ul>
     */
    enum OverflowPolicy {
        REJECT,
        SHORTEN_DURATION,
        MOVE_NEXT_DAY,
        DROP_OVERFLOW;

        public static OverflowPolicy fromParam(String raw) {
            if (raw == null || raw.isBlank()) {
                return REJECT;
            }
            return switch (raw.trim().toUpperCase()) {
                case "SHORTEN", "SHORTEN_DURATION" -> SHORTEN_DURATION;
                case "MOVE_NEXT_DAY", "NEXT_DAY" -> MOVE_NEXT_DAY;
                case "DROP", "DROP_OVERFLOW", "REMOVE" -> DROP_OVERFLOW;
                default -> REJECT;
            };
        }
    }

    /**
     * Updates an activity and, when {@code cascadeBelow} is true, shifts all subsequent unlocked activities
     * in the same day to keep each stop's duration and reasonable travel gaps without touching locked stops.
     *
     * @return number of subsequent activities whose times were adjusted
     */
    default int updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form, boolean cascadeBelow) {
        return updateActivity(tripId, activityId, userId, form, cascadeBelow, OverflowPolicy.REJECT);
    }

    default int updateActivity(Long tripId, Long activityId, Long userId, ActivityForm form,
                               boolean cascadeBelow, OverflowPolicy overflowPolicy) {
        updateActivity(tripId, activityId, userId, form);
        return 0;
    }

    /**
     * Inline time-only update for one activity on the itinerary page, optionally cascading to subsequent unlocked stops.
     *
     * @return number of subsequent activities whose times were adjusted
     */
    default int updateActivityTime(Long tripId, Long activityId, Long userId,
                                   java.time.LocalTime startTime, java.time.LocalTime endTime, boolean cascadeBelow) {
        return updateActivityTime(tripId, activityId, userId, startTime, endTime, cascadeBelow, OverflowPolicy.REJECT);
    }

    default int updateActivityTime(Long tripId, Long activityId, Long userId,
                                   java.time.LocalTime startTime, java.time.LocalTime endTime,
                                   boolean cascadeBelow, OverflowPolicy overflowPolicy) {
        ActivityForm form = activityForm(tripId, activityId, userId);
        form.setStartTime(startTime);
        form.setEndTime(endTime);
        return updateActivity(tripId, activityId, userId, form, cascadeBelow, overflowPolicy);
    }

    /**
     * Counts unlocked activities positioned after {@code activityId} in the same day.
     */
    default int countSubsequentUnlockedActivities(Long tripId, Long activityId, Long userId) {
        return 0;
    }

    /** W13-2.3: time, order and day of every activity of the trip (Trip Owner only), before / after a change. */
    default List<TimeChange.Snapshot> timeSnapshot(Long tripId, Long userId) {
        return List.of();
    }

    /**
     * W13-2.3 (UC033 alternative flow): runs the time change without saving it and lists the activities that would move;
     * locked activities below keep their time. A rule error is returned in the preview, not thrown.
     */
    default TimeChange.Preview previewActivityTime(Long tripId, Long activityId, Long userId,
                                                   java.time.LocalTime startTime, java.time.LocalTime endTime,
                                                   boolean cascadeBelow) {
        return TimeChange.Preview.failed("Không xem trước được.");
    }

    /** W13-2.3 undo: puts back the times, order and days of a snapshot taken before the last change. */
    default void restoreTimes(Long tripId, Long userId, List<TimeChange.Snapshot> snapshot) {
    }

    void deleteActivity(Long tripId, Long activityId, Long userId);

    /** Moves an activity one place up or down in its day; the times then follow the new order (GBR-20). */
    void moveActivity(Long tripId, Long activityId, Long userId, Direction direction);

    /** Drag and drop on the day page (UC035): the given order becomes the order of the day, the times follow (GBR-20); a locked activity keeps its place. */
    void reorderActivities(Long tripId, Long dayId, Long userId, List<Long> activityIds);

    /** Basic facts of a trip for other modules; no permission check. */
    TripBrief brief(Long tripId);

    /** A second ACTIVE member makes the itinerary a trip: DRAFT becomes UPCOMING and never returns (DR-52). */
    void promoteToTrip(Long tripId);

    /**
     * UC020: budget range per person and a short day-by-day itinerary for the invitation page. No permission check:
     * the member module only calls it for a person holding a valid invitation or join link.
     */
    com.vietmate.itinerary.dto.TripPreview preview(Long tripId);

    /** The new-owner vote is over: trips.owner_id follows the new OWNER row of trip_members (UC066, BR-11, DR-05). */
    void changeOwner(Long tripId, Long newOwnerId);

    /** The last place was taken: the trip leaves the public list (DR-12). */
    void takeOffPublicList(Long tripId);

    /** Locks or unlocks an activity (DR-10). */
    void toggleLock(Long tripId, Long activityId, Long userId);

    void saveTransport(Long tripId, Long activityId, Long userId, TransportForm form);

    /** Deletes the transport details together with their files. */
    void deleteTransport(Long tripId, Long activityId, Long userId);

    /** Adds or replaces the vehicle photo or the booking receipt: JPG, PNG or PDF of up to 5 MB (UC038, UC039, DR-50). */
    void attachTransportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind, MultipartFile file);

    void removeTransportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind);

    /** The owner and ACTIVE members of the trip may open the files (UC037, DR-50). */
    TransportFile transportFile(Long tripId, Long activityId, Long userId, TransportFileKind kind);
}
