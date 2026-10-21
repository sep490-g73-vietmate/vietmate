package com.vietmate.ai.service;

import com.vietmate.ai.AiTestData;
import com.vietmate.ai.dto.ItineraryDraft;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ItineraryDraftParserTest {

    private final ItineraryDraftParser parser = new ItineraryDraftParser();

    @Test
    @DisplayName("Valid JSON wrapped in ```json fences is parsed")
    void parsesFencedJson() {
        ItineraryDraft draft = parser.parse("```json\n" + AiTestData.GOOD_JSON + "\n```", 1);

        assertThat(draft.days()).hasSize(1);
        assertThat(draft.days().get(0).activities()).hasSize(3);
        assertThat(draft.days().get(0).activities().get(1).travelFromPrevious().minutes()).isEqualTo(15);
        assertThat(draft.sumOfCosts()).isEqualTo(500_000);
        assertThat(draft.notes()).containsExactly("mang áo mưa");
    }

    @Test
    @DisplayName("Wrong number of days is rejected")
    void wrongDayCount() {
        assertThatThrownBy(() -> parser.parse(AiTestData.GOOD_JSON, 2))
                .isInstanceOf(InvalidAiOutputException.class)
                .hasMessageContaining("cần 2 ngày nhưng có 1 ngày");
    }

    @Test
    @DisplayName("Bad times and missing place are all reported")
    void badActivity() {
        String json = """
                {"days":[{"day":1,"activities":[{"start":"9h","end":"10:00","place":""},
                {"start":"11:00","end":"10:30","place":"X"}]}]}""";

        assertThatThrownBy(() -> parser.parse(json, 1))
                .isInstanceOfSatisfying(InvalidAiOutputException.class, e -> assertThat(e.problems())
                        .anyMatch(p -> p.contains("thiếu tên địa điểm"))
                        .anyMatch(p -> p.contains("HH:mm"))
                        .anyMatch(p -> p.contains("giờ kết thúc phải sau giờ bắt đầu")));
    }

    @Test
    @DisplayName("Text that is not JSON is rejected")
    void notJson() {
        assertThatThrownBy(() -> parser.parse("Xin lỗi, tôi không thể giúp", 1))
                .isInstanceOf(InvalidAiOutputException.class)
                .hasMessageContaining("không đọc được JSON");
    }

    @Test
    @DisplayName("Days numbered out of order are rejected")
    void dayNumbering() {
        String json = AiTestData.GOOD_JSON.replace("\"day\":1", "\"day\":2");

        assertThatThrownBy(() -> parser.parse(json, 1)).hasMessageContaining("được đánh số 2");
    }
}
