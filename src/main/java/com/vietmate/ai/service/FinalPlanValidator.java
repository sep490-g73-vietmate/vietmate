package com.vietmate.ai.service;

import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ActivityType;
import com.vietmate.itinerary.entity.ItineraryDay;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Last step of every AI plan (UC041 create, UC042 re-plan): runs after the meal / overnight cards are placed
 * and the travel times are aligned, because the alignment only pushes later activities further back.
 * It never pushes a stop past the end of the day; instead it removes what breaks a rule:
 * <ul>
 *   <li>a daytime-only sight (mountain, waterfall, cable car, museum…) placed in the evening;</li>
 *   <li>a sight that would end after the day limit (22:00, or 23:59 with a late-night outing, or the
 *       user's own "về trước …" time) or that crosses midnight;</li>
 *   <li>a sight that starts after its known closing time; one that only ends after it is cut at the
 *       closing time, or removed when less than {@value #MIN_VISIT_MINUTES} minutes would be left.</li>
 * </ul>
 * Generic meal / overnight cards go back to their fixed time window when it is free, and any overlap left is
 * removed by moving the later activity. Locked activities are never touched (UC036).
 */
public final class FinalPlanValidator {

    /** Shortest stay that still counts as a visit when a stop is cut at the closing time. */
    static final int MIN_VISIT_MINUTES = 30;

    /** Type code and opening hours of a sight ("07:30-17:00"); either may be null. */
    public record PlaceFacts(String placeType, String openingHours) {
    }

    private FinalPlanValidator() {
    }

    /**
     * @param day       the day to check (its activities are changed in place)
     * @param dayLimit  latest end of a sight that day
     * @param facts     place facts of an activity (never null; fields may be null)
     * @return one sentence per removed activity, for the log / the page message
     */
    public static List<String> validateDay(ItineraryDay day, LocalTime dayLimit, Function<Activity, PlaceFacts> facts) {
        List<String> notes = new ArrayList<>();
        LocalTime limit = dayLimit == null ? SightTiming.DAY_END : dayLimit;

        // 1. remove sights that break a rule
        for (Activity a : sorted(day)) {
            if (a.isLocked() || isCard(a) || isDeparture(a) || a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            PlaceFacts f = facts.apply(a);
            String type = f == null ? null : f.placeType();
            String hours = f == null ? null : f.openingHours();
            String why = null;
            if (!SightTiming.isOpenOnDate(a.getPlaceName(), day.getDate())) {
                why = "không họp/mở cửa vào ngày " + day.getDate().getDayOfWeek();
            } else if (SightTiming.isMorningOnlyMarket(a.getPlaceName())
                    && !a.getStartTime().isBefore(LocalTime.of(12, 0))) {
                why = "chợ phiên chỉ họp buổi sáng";
            } else if (!a.getStartTime().isBefore(SightTiming.EVENING_FROM)
                    && !SightTiming.eveningOk(type, a.getPlaceName(), hours)) {
                why = "chỉ phù hợp đi ban ngày";
            } else if (SightTiming.eveningOnly(a.getPlaceName(), hours)
                    && a.getStartTime().isBefore(LocalTime.of(16, 0))) {
                why = "chỉ hoạt động buổi tối";
            } else if (a.getEndTime().isBefore(a.getStartTime()) || a.getEndTime().isAfter(limit)) {
                why = "sẽ kết thúc sau " + limit;
            } else {
                LocalTime[] oc = SightTiming.openClose(hours);
                if (oc != null && oc[1].isAfter(oc[0]) && a.getStartTime().isBefore(oc[0])
                        && Duration.between(oc[0], a.getEndTime()).toMinutes() >= MIN_VISIT_MINUTES) {
                    a.setStartTime(oc[0]);   // arrives before it opens
                }
                if (oc != null && oc[1].isAfter(oc[0]) && !a.getEndTime().isAfter(oc[0])) {
                    why = "chưa mở cửa trước " + oc[0];
                } else if (oc != null && oc[1].isAfter(oc[0]) && !a.getStartTime().isBefore(oc[1])) {
                    why = "đã đóng cửa lúc " + oc[1];
                } else if (oc != null && oc[1].isAfter(oc[0]) && a.getEndTime().isAfter(oc[1])) {
                    // ends after closing time: keep the part before closing when it is still a real visit
                    if (Duration.between(a.getStartTime(), oc[1]).toMinutes() >= MIN_VISIT_MINUTES) {
                        a.setEndTime(oc[1]);
                    } else {
                        why = "đóng cửa lúc " + oc[1] + ", không đủ thời gian tham quan";
                    }
                } else if (a.getEndTime().isAfter(SightTiming.EVENING_FROM.plusMinutes(30))
                        && !SightTiming.eveningOk(type, a.getPlaceName(), hours)) {
                    // a daytime sight that starts in the afternoon must not run on into the dark
                    if (Duration.between(a.getStartTime(), SightTiming.EVENING_FROM).toMinutes() >= MIN_VISIT_MINUTES) {
                        a.setEndTime(SightTiming.EVENING_FROM);
                    } else {
                        why = "chỉ phù hợp đi ban ngày";
                    }
                } else {
                    LocalTime[] nb = SightTiming.noonBreak(a.getPlaceName());
                    if (nb != null && a.getStartTime().isBefore(nb[1]) && a.getEndTime().isAfter(nb[0])) {
                        // Trim or shift out of lunch break if possible, else drop
                        if (a.getStartTime().isBefore(nb[0]) && Duration.between(a.getStartTime(), nb[0]).toMinutes() >= 40) {
                            a.setEndTime(nb[0]);
                        } else if (a.getEndTime().isAfter(nb[1]) && Duration.between(nb[1], a.getEndTime()).toMinutes() >= 40) {
                            a.setStartTime(nb[1]);
                        } else {
                            why = "trùng khung giờ nghỉ trưa (" + nb[0] + "–" + nb[1] + ")";
                        }
                    }
                }
            }
            if (why != null) {
                notes.add("Bỏ \"" + a.getPlaceName() + "\" (" + a.getStartTime() + " – " + a.getEndTime() + "): " + why + ".");
                day.getActivities().remove(a);
            }
        }

        // 2. generic meal / overnight cards back to their fixed window when that time is free
        List<Activity> acts = sorted(day);
        for (int i = 0; i < acts.size(); i++) {
            Activity a = acts.get(i);
            if (a.isLocked() || !isGenericCard(a)) {
                continue;
            }
            String kind = FixedSlotScheduleHelper.slotKindOf(a.getPlaceId(), a.getPlaceName(), a.getDetails(),
                    a.getReason(), a.getStartTime());
            LocalTime fs = FixedSlotScheduleHelper.fixedStartForKind(kind);
            LocalTime fe = FixedSlotScheduleHelper.fixedEndForKind(kind);
            if (fs == null || fe == null) {
                continue;
            }
            LocalTime prevEnd = i > 0 ? acts.get(i - 1).getEndTime() : null;
            LocalTime nextStart = i + 1 < acts.size() ? acts.get(i + 1).getStartTime() : null;
            if ("LODGING".equals(kind)) {
                // overnight card: right after the last stop of the day, never before 21:00
                LocalTime start = prevEnd != null && prevEnd.plusMinutes(10).isAfter(fs) && prevEnd.isAfter(LocalTime.of(5, 0))
                        ? prevEnd.plusMinutes(10) : fs;
                if (start.isAfter(LocalTime.of(23, 0))) {
                    start = LocalTime.of(23, 0);
                }
                a.setStartTime(start);
                a.setEndTime(start.plusMinutes(Math.min(60, Duration.between(start, LocalTime.of(23, 59)).toMinutes())));
                continue;
            }
            if (fs.equals(a.getStartTime())) {
                continue;   // already in its window (a long noon rest keeps its 12:00 – 14:00)
            }
            long len = a.getStartTime() != null && a.getEndTime() != null && a.getEndTime().isAfter(a.getStartTime())
                    ? Duration.between(a.getStartTime(), a.getEndTime()).toMinutes()
                    : Duration.between(fs, fe).toMinutes();
            LocalTime end = fs.plusMinutes(len);
            boolean free = (prevEnd == null || !prevEnd.isAfter(fs)) && (nextStart == null || !nextStart.isBefore(end));
            if (free) {
                a.setStartTime(fs);
                a.setEndTime(end);
            }
        }

        // 3. no overlap left: move the later activity, drop a sight that no longer fits the day
        acts = sorted(day);
        LocalTime prevEnd = null;
        for (Activity a : acts) {
            if (a.getStartTime() == null || a.getEndTime() == null) {
                continue;
            }
            if (prevEnd != null && a.getStartTime().isBefore(prevEnd) && !a.isLocked()) {
                long len = Math.max(15, Duration.between(a.getStartTime(), a.getEndTime()).toMinutes());
                LocalTime start = prevEnd.plusMinutes(5);
                LocalTime end = start.plusMinutes(len);
                boolean pastMidnight = end.isBefore(start);
                if (!isCard(a) && (pastMidnight || end.isAfter(limit))) {
                    notes.add("Bỏ \"" + a.getPlaceName() + "\": không còn đủ thời gian trong ngày.");
                    day.getActivities().remove(a);
                    continue;
                }
                if (pastMidnight || end.isAfter(SightTiming.LATE_NIGHT_END)) {
                    end = SightTiming.LATE_NIGHT_END;
                    if (!start.isBefore(end)) {
                        start = end.minusMinutes(15);
                    }
                }
                a.setStartTime(start);
                a.setEndTime(end);
            }
            if (prevEnd == null || a.getEndTime().isAfter(prevEnd)) {
                prevEnd = a.getEndTime();
            }
        }

        short seq = 1;
        for (Activity a : sorted(day)) {
            a.setSequence(seq++);
        }
        return notes;
    }

    /** Meal / overnight card (generic or with a chosen place). */
    public static boolean isCard(Activity a) {
        return a.getActivityType() == ActivityType.MEAL || a.getActivityType() == ActivityType.STAY
                || FixedSlotScheduleHelper.isPendingPlaceId(a.getPlaceId());
    }

    /** Card for which no real restaurant / hotel has been chosen yet. */
    public static boolean isGenericCard(Activity a) {
        return isCard(a) && FixedSlotScheduleHelper.isPendingChoice(a.getPlaceId(), a.getPlaceName());
    }

    /** "Khởi hành từ …" stop at the start of a day (leaving last night's lodging). */
    private static boolean isDeparture(Activity a) {
        return a.getPlaceName() != null && a.getPlaceName().startsWith("Khởi hành từ ");
    }

    private static List<Activity> sorted(ItineraryDay day) {
        List<Activity> acts = new ArrayList<>(day.getActivities());
        acts.sort(Comparator
                .comparing((Activity a) -> a.getStartTime() == null ? LocalTime.MAX : a.getStartTime())
                .thenComparing(a -> a.getSequence() == null ? Short.MAX_VALUE : a.getSequence()));
        return acts;
    }
}
