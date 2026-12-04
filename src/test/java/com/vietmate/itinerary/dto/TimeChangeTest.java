package com.vietmate.itinerary.dto;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** W13-2.3: comparing two snapshots of the itinerary times. */
class TimeChangeTest {

    private static TimeChange.Snapshot snap(long id, long day, String start, String end) {
        return new TimeChange.Snapshot(id, day, (short) id, LocalTime.parse(start), LocalTime.parse(end), "Stop " + id, false);
    }

    @Test
    void diffKeepsOnlyTheActivitiesWhoseTimeOrDayChanged() {
        List<TimeChange.Snapshot> before = List.of(snap(1, 10, "08:00", "09:00"), snap(2, 10, "10:00", "11:00"), snap(3, 10, "12:00", "13:00"));
        List<TimeChange.Snapshot> after = List.of(snap(1, 10, "08:00", "09:00"), snap(2, 10, "10:30", "11:30"), snap(3, 11, "12:00", "13:00"));

        List<TimeChange.Shift> shifts = TimeChange.diff(before, after);

        assertThat(shifts).extracting(TimeChange.Shift::activityId).containsExactly(2L, 3L);
        assertThat(shifts.get(0).label()).isEqualTo("+30 phút");
        assertThat(shifts.get(1).dayChanged()).isTrue();
    }

    @Test
    void labelShowsHoursAndEarlierMoves() {
        TimeChange.Shift earlier = new TimeChange.Shift(1L, "A", LocalTime.of(10, 0), LocalTime.of(11, 0),
                LocalTime.of(8, 45), LocalTime.of(9, 45), false);
        TimeChange.Shift late = new TimeChange.Shift(2L, "B", LocalTime.of(20, 0), LocalTime.of(21, 0),
                LocalTime.of(21, 30), LocalTime.of(22, 30), false);

        assertThat(earlier.label()).isEqualTo("−1 giờ 15 phút");
        assertThat(earlier.late()).isFalse();
        assertThat(late.label()).isEqualTo("+1 giờ 30 phút");
        assertThat(late.late()).isTrue();
    }

    @Test
    void undoNeedsTheSameActivitiesBeforeAndAfter() {
        List<TimeChange.Snapshot> before = List.of(snap(1, 10, "08:00", "09:00"), snap(2, 10, "10:00", "11:00"));

        assertThat(TimeChange.sameActivities(before, List.of(snap(2, 10, "10:00", "11:00"), snap(1, 10, "08:30", "09:30")))).isTrue();
        assertThat(TimeChange.sameActivities(before, List.of(snap(1, 10, "08:00", "09:00")))).isFalse();
    }
}
