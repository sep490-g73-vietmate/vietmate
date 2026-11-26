package com.vietmate.ai.dto;

import com.vietmate.ai.service.UserPromptConstraints;
import com.vietmate.itinerary.entity.TripTravelStyle;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** UC041: suggested requests of the AI form become request text the constraint parser understands. */
class AiRequestOptionTest {

    @Test
    void unknownCodesAreIgnoredAndOrderIsFixed() {
        List<AiRequestOption> opts = AiRequestOption.parse(List.of("vegetarian", "BOGUS", "ELDERLY_KIDS", "VEGETARIAN"));

        assertThat(opts).containsExactly(AiRequestOption.ELDERLY_KIDS, AiRequestOption.VEGETARIAN);
        assertThat(AiRequestOption.parse(null)).isEmpty();
    }

    @Test
    void dayLimitsBecomeFirstDayStartAndLastDayEnd() {
        String text = AiRequestOption.buildRequest(List.of(AiRequestOption.DAY_LIMITS), 11, 16, null);
        UserPromptConstraints c = UserPromptConstraints.parse(text);

        assertThat(c.earliestStartForDay(1, 3, null)).contains(LocalTime.of(11, 0));
        assertThat(c.earliestStartForDay(2, 3, null)).isEmpty();
        assertThat(c.latestEndForDay(3, 3, null)).contains(LocalTime.of(16, 0));
    }

    @Test
    void hoursOutsideTheDayAreDropped() {
        assertThat(AiRequestOption.buildRequest(List.of(AiRequestOption.DAY_LIMITS), 3, 23, "  ")).isEmpty();
    }

    @Test
    void otherOptionsDoNotSetStartOrEndTimes() {
        List<AiRequestOption> others = Arrays.stream(AiRequestOption.values())
                .filter(o -> o != AiRequestOption.DAY_LIMITS).toList();
        UserPromptConstraints c = UserPromptConstraints.parse(AiRequestOption.buildRequest(others, null, null, null));

        for (int day = 1; day <= 3; day++) {
            assertThat(c.earliestStartForDay(day, 3, null)).as("start of day %d", day).isEqualTo(Optional.empty());
            assertThat(c.latestEndForDay(day, 3, null)).as("end of day %d", day).isEqualTo(Optional.empty());
        }
    }

    @Test
    void elderlyOptionMakesThePaceRelaxedAndFreeTextComesLast() {
        String text = AiRequestOption.buildRequest(List.of(AiRequestOption.ELDERLY_KIDS), null, null, "Không đi chùa");

        assertThat(UserPromptConstraints.parse(text).inferredStyle()).isEqualTo(TripTravelStyle.RELAXED);
        assertThat(text).endsWith("Không đi chùa");
    }

    @Test
    void groupsKeepTheFormOrder() {
        assertThat(AiRequestOption.grouped().keySet())
                .containsExactly("Người đi cùng", "Thời gian", "Chi phí", "Ăn uống", "Khác");
    }
}
