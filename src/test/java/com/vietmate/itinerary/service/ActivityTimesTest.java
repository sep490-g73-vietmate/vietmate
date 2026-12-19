package com.vietmate.itinerary.service;

import com.vietmate.itinerary.entity.Activity;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityTimesTest {

    private static Activity a(String start, String end, boolean locked) {
        Activity a = new Activity();
        a.setStartTime(start == null ? null : LocalTime.parse(start));
        a.setEndTime(end == null ? null : LocalTime.parse(end));
        a.setLocked(locked);
        return a;
    }

    @Test
    void keepsDurationsAndRemovesOverlap() {
        Activity b = a("10:00", "11:30", false);
        Activity first = a("08:00", "09:00", false);
        ActivityTimes.reflow(List.of(b, first), LocalTime.of(8, 0));

        assertThat(b.getStartTime()).isEqualTo(LocalTime.of(8, 0));
        assertThat(b.getEndTime()).isEqualTo(LocalTime.of(9, 30));
        assertThat(first.getStartTime()).isEqualTo(LocalTime.of(9, 45));   // + 15 min travel (BR-20)
        assertThat(first.getEndTime()).isEqualTo(LocalTime.of(10, 45));
    }

    @Test
    void lockedActivityKeepsItsTimeAndLaterOnesFollowIt() {
        Activity x = a("08:00", "09:00", false);
        Activity lunch = a("11:30", "12:30", true);
        Activity y = a("09:00", "10:00", false);
        ActivityTimes.reflow(List.of(x, lunch, y), LocalTime.of(8, 0));

        assertThat(lunch.getStartTime()).isEqualTo(LocalTime.of(11, 30));
        assertThat(y.getStartTime()).isEqualTo(LocalTime.of(12, 45));   // after the locked lunch + 15 min travel
        assertThat(y.getEndTime()).isEqualTo(LocalTime.of(13, 45));
    }

    @Test
    void mealCardKeepsItsTimeAndAMovedSightGoesAfterIt() {
        Activity x = a("08:30", "10:30", false);
        Activity lunch = a("12:00", "13:00", false);
        lunch.setActivityType(com.vietmate.itinerary.entity.ActivityType.MEAL);
        Activity y = a("14:00", "16:00", false);   // dragged before lunch: 10:45 – 12:45 would cut into lunch
        ActivityTimes.reflow(List.of(x, y, lunch), LocalTime.of(8, 30));

        assertThat(lunch.getStartTime()).isEqualTo(LocalTime.of(12, 0));
        assertThat(y.getStartTime()).isEqualTo(LocalTime.of(13, 15));
        assertThat(y.getSequence()).isEqualTo((short) 3);   // sequence follows the times
    }

    @Test
    void activitiesWithoutTimesAreSkipped() {
        Activity none = a(null, null, false);
        Activity x = a("14:00", "15:00", false);
        ActivityTimes.reflow(List.of(none, x), LocalTime.of(8, 0));

        assertThat(none.getStartTime()).isNull();
        assertThat(x.getStartTime()).isEqualTo(LocalTime.of(8, 0));
    }

    @Test
    void doesNotWrapPastMidnight() {
        Activity late = a("01:00", "03:00", false);
        ActivityTimes.reflow(List.of(late), LocalTime.of(23, 0));

        assertThat(late.getStartTime()).isEqualTo(LocalTime.of(1, 0));
    }

    @Test
    void earliestStartIgnoresUntimedActivities() {
        assertThat(ActivityTimes.earliestStart(List.of(a(null, null, false), a("09:00", "10:00", false), a("07:30", "08:00", true))))
                .isEqualTo(LocalTime.of(7, 30));
        assertThat(ActivityTimes.earliestStart(List.of())).isNull();
    }
}
