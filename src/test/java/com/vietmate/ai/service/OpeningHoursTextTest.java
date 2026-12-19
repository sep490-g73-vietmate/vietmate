package com.vietmate.ai.service;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

class OpeningHoursTextTest {

    private static final LocalTime NOON = LocalTime.of(12, 0);
    private static final LocalTime EVENING = LocalTime.of(18, 30);

    @Test
    void readsTheHoursOfTheDayAndTheTime() {
        String h = "Mo-Fr 07:00-14:00,17:00-22:00; Sa 17:00-22:00; Su off";
        assertThat(OpeningHoursText.closedAt(h, DayOfWeek.MONDAY, NOON)).isFalse();
        assertThat(OpeningHoursText.closedAt(h, DayOfWeek.MONDAY, LocalTime.of(15, 0))).isTrue();
        assertThat(OpeningHoursText.closedAt(h, DayOfWeek.SATURDAY, NOON)).isTrue();
        assertThat(OpeningHoursText.closedAt(h, DayOfWeek.SUNDAY, EVENING)).isTrue();
        assertThat(OpeningHoursText.shown(h, DayOfWeek.MONDAY)).isEqualTo("07:00 – 14:00, 17:00 – 22:00");
    }

    @Test
    void aTripWithoutDatesHidesOnlyWhatIsClosedOnEveryDay() {
        assertThat(OpeningHoursText.closedAt("Sa,Su 10:00-22:00", null, NOON)).isFalse();
        assertThat(OpeningHoursText.closedAt("17:00-23:00", null, NOON)).isTrue();
        assertThat(OpeningHoursText.closedAt("Sa,Su 10:00-22:00", DayOfWeek.TUESDAY, NOON)).isTrue();
    }

    @Test
    void handlesMidnightAndAllDay() {
        assertThat(OpeningHoursText.closedAt("17:00-02:00", DayOfWeek.FRIDAY, EVENING)).isFalse();
        assertThat(OpeningHoursText.closedAt("10:00-24:00", DayOfWeek.FRIDAY, EVENING)).isFalse();
        assertThat(OpeningHoursText.closedAt("24/7", DayOfWeek.FRIDAY, NOON)).isFalse();
        assertThat(OpeningHoursText.closedAt("00:00-24:00", DayOfWeek.FRIDAY, NOON)).isFalse();
        assertThat(OpeningHoursText.closedAt("closed", DayOfWeek.FRIDAY, NOON)).isTrue();
    }

    @Test
    void unknownTextNeverHidesAPlace() {
        for (String h : new String[] {null, "", "10:00+", "Apr-Oct 08:00-17:00", "Mo-Su 08:00-17:00; PH off", "sunrise-sunset",
                "{\"periods\":[]}", "99:00-10:00"}) {
            assertThat(OpeningHoursText.closedAt(h, DayOfWeek.MONDAY, LocalTime.of(3, 0))).as(h).isFalse();
        }
    }
}
