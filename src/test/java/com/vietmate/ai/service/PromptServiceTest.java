package com.vietmate.ai.service;

import com.vietmate.ai.AiTestData;
import com.vietmate.ai.dto.Pace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;

import static org.assertj.core.api.Assertions.assertThat;

class PromptServiceTest {

    private final PromptService prompts = new PromptService();

    @Test
    @DisplayName("System instruction is loaded from prompts/itinerary-system.txt")
    void systemInstructionLoaded() {
        assertThat(prompts.systemInstruction()).contains("VietMate").contains("\"days\"").contains("HH:mm");
    }

    @Test
    @DisplayName("User text has the eight lines in the training-sheet order")
    void userTextEightLines() {
        String text = prompts.userText(AiTestData.request(2, 4_000_000, Pace.SLOW));

        assertThat(text.split("\n")).containsExactly(
                "Điểm đến: Đà Lạt",
                "Số ngày: 2 (ngày bắt đầu: thứ Bảy)",
                "Số người: 4 (2 người lớn, 2 trẻ em 6 và 9 tuổi)",
                "Ngân sách: 4.000.000đ cho cả nhóm, chưa gồm chi phí đi đến Đà Lạt",
                "Sở thích: thiên nhiên, chụp ảnh",
                "Nhịp độ: chậm",
                "Phương tiện tại chỗ: taxi",
                "Nơi ở: khu trung tâm");
    }

    @Test
    void weekdayAndMoneyFormats() {
        assertThat(PromptService.weekday(DayOfWeek.SUNDAY)).isEqualTo("Chủ nhật");
        assertThat(PromptService.weekday(DayOfWeek.MONDAY)).isEqualTo("thứ Hai");
        assertThat(PromptService.money(1_250_000)).isEqualTo("1.250.000đ");
    }
}
