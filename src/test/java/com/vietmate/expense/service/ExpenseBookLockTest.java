package com.vietmate.expense.service;

import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ExpenseBookLockTest {

    private static Trip trip(TripStatus status, LocalDate end) {
        Trip t = new Trip();
        t.setStatus(status);
        t.setEndDate(end);
        return t;
    }

    @Test
    @DisplayName("DR-24: a trip that is not COMPLETED is never locked")
    void openTrip() {
        Trip t = trip(TripStatus.ONGOING, LocalDate.of(2026, 12, 1));
        assertThat(ExpenseBookLock.locked(t, LocalDate.of(2027, 1, 1))).isFalse();
        assertThat(ExpenseBookLock.finalCloseUntil(t)).isNull();
    }

    @Test
    @DisplayName("DR-24: a COMPLETED trip stays open up to and including the 7th day after its end, then locks")
    void finalRoundWindow() {
        Trip t = trip(TripStatus.COMPLETED, LocalDate.of(2026, 12, 1));
        assertThat(ExpenseBookLock.finalCloseUntil(t)).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(ExpenseBookLock.locked(t, LocalDate.of(2026, 12, 8))).isFalse();
        assertThat(ExpenseBookLock.locked(t, LocalDate.of(2026, 12, 9))).isTrue();
    }

    @Test
    @DisplayName("DR-24: a COMPLETED trip without an end date is locked")
    void noEndDate() {
        assertThat(ExpenseBookLock.locked(trip(TripStatus.COMPLETED, null), LocalDate.of(2026, 12, 1))).isTrue();
    }
}
