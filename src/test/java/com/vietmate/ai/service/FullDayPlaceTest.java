package com.vietmate.ai.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A whole-day place ("ăn trưa ngay trong khu") is not a lunch card; the drive card is not a place. */
class FullDayPlaceTest {

    private static final String TRANG_AN = "Khu du lịch sinh thái Tràng An";
    private static final String NOTE = "Điểm này cần gần trọn ngày, ăn trưa ngay trong khu.";

    private static FeasibilityRules.Stop stop(String name, int from, int to, FeasibilityRules.StopKind kind,
                                              boolean custom) {
        return new FeasibilityRules.Stop(1L, name, LocalTime.of(from, 0), LocalTime.of(to, 0), BigDecimal.ZERO,
                kind, custom, false, true, List.of(), null, null, true);
    }

    @Test
    void wholeDayPlaceIsNeverALunchSlot() {
        assertThat(SightTiming.isFullDay(null, TRANG_AN)).isTrue();
        assertThat(FixedSlotScheduleHelper.slotKindOf("VNT-1", TRANG_AN, null, NOTE, LocalTime.of(10, 5))).isNull();
        // a real lunch stop is still recognised
        assertThat(FixedSlotScheduleHelper.slotKindOf("r1", "Nhà hàng Cơm Niêu", null, "Ăn trưa",
                LocalTime.of(12, 0))).isEqualTo("LUNCH");
    }

    @Test
    void wholeDayPlaceCountsAsLunchAndTheDriveIsNoCustomPlace() {
        var day = new FeasibilityRules.Day(3, null, List.of(
                stop(TripLegs.transferCardName("Hà Nội", "Ninh Bình"), 7, 10, FeasibilityRules.StopKind.SIGHT, true),
                stop(TRANG_AN, 10, 17, FeasibilityRules.StopKind.SIGHT, false),
                stop("Ăn tối (Chưa chọn nhà hàng)", 18, 19, FeasibilityRules.StopKind.MEAL, false)));
        var result = FeasibilityRules.evaluate(new FeasibilityRules.Plan(null, null, List.of(day)));
        assertThat(result.issues()).noneMatch(i -> "MISSING_MEALS".equals(i.rule()) || "CUSTOM_PLACE".equals(i.rule()));
    }
}
