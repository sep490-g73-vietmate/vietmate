package com.vietmate.itinerary.dto;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * W13-2.3 (UC033 / UC035, BR-20): what a time change or a reorder did to the other activities of the trip.
 * Used for the preview before saving, the amber highlight after saving and the "Hoàn tác" (undo) button.
 */
public final class TimeChange {

    /** Times after this hour get a warning in the preview (late in the evening). */
    public static final LocalTime LATE = LocalTime.of(22, 0);

    private TimeChange() {
    }

    /** Time, order and day of one activity at one moment; the undo puts these values back. */
    public record Snapshot(Long activityId, Long dayId, Short sequence, LocalTime start, LocalTime end,
                           String placeName, boolean locked) implements java.io.Serializable {
    }

    /** One activity whose time moved. */
    public record Shift(Long activityId, String placeName, LocalTime oldStart, LocalTime oldEnd,
                        LocalTime newStart, LocalTime newEnd, boolean dayChanged) implements java.io.Serializable {

        /** Minutes the start moved (positive = later); 0 when a time is missing. */
        public long minutes() {
            LocalTime from = oldStart != null ? oldStart : oldEnd;
            LocalTime to = newStart != null ? newStart : newEnd;
            return from == null || to == null ? 0 : Duration.between(from, to).toMinutes();
        }

        /** "+30 phút", "−1 giờ 15 phút". */
        public String label() {
            long m = minutes();
            if (m == 0) {
                return "đổi giờ";
            }
            long a = Math.abs(m);
            String text = a >= 60 ? (a / 60) + " giờ" + (a % 60 > 0 ? " " + (a % 60) + " phút" : "") : a + " phút";
            return (m > 0 ? "+" : "−") + text;
        }

        public boolean late() {
            return newEnd != null && newEnd.isAfter(LATE);
        }
    }

    /** Preview answer: the shifts, the locked activities that keep their time, warnings, or the rule error. */
    public record Preview(boolean ok, String error, List<Shift> shifts, List<String> kept, List<String> warnings) {
        public static Preview failed(String error) {
            return new Preview(false, error, List.of(), List.of(), List.of());
        }
    }

    /** Activities whose start, end or day differ between the two snapshots (the edited one included). */
    public static List<Shift> diff(Collection<Snapshot> before, Collection<Snapshot> after) {
        Map<Long, Snapshot> old = new HashMap<>();
        for (Snapshot s : before) {
            old.put(s.activityId(), s);
        }
        List<Shift> out = new ArrayList<>();
        for (Snapshot n : after) {
            Snapshot o = old.get(n.activityId());
            if (o == null) {
                continue;
            }
            boolean dayChanged = !Objects.equals(o.dayId(), n.dayId());
            if (dayChanged || !Objects.equals(o.start(), n.start()) || !Objects.equals(o.end(), n.end())) {
                out.add(new Shift(n.activityId(), n.placeName(), o.start(), o.end(), n.start(), n.end(), dayChanged));
            }
        }
        return out;
    }

    /** Map activity id → shift, for the page. */
    public static Map<Long, Shift> byActivity(List<Shift> shifts) {
        Map<Long, Shift> m = new LinkedHashMap<>();
        for (Shift s : shifts) {
            m.put(s.activityId(), s);
        }
        return m;
    }

    /** True when every activity of the first snapshot still exists, so the undo can put all of them back. */
    public static boolean sameActivities(Collection<Snapshot> before, Collection<Snapshot> after) {
        return before.stream().map(Snapshot::activityId).collect(java.util.stream.Collectors.toSet())
                .equals(after.stream().map(Snapshot::activityId).collect(java.util.stream.Collectors.toSet()));
    }
}
