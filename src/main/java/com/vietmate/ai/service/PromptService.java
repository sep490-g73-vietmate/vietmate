package com.vietmate.ai.service;

import com.vietmate.ai.dto.ItineraryRequest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.util.Locale;

/**
 * Builds the prompt for itinerary generation. The system instruction lives in
 * prompts/itinerary-system.txt and the user text always has the same eight lines, so that the
 * application sends exactly what the fine-tuning samples contain (see TrainingDataExporter).
 */
@Service
public class PromptService {

    public static final String SYSTEM_PROMPT_RESOURCE = "prompts/itinerary-system.txt";

    private final String systemInstruction;

    public PromptService() {
        this.systemInstruction = loadSystemInstruction();
    }

    public String systemInstruction() {
        return systemInstruction;
    }

    /** The eight input lines, in the order used by the training sheets. */
    public String userText(ItineraryRequest r) {
        String group = r.groupDescription() == null || r.groupDescription().isBlank()
                ? String.valueOf(r.groupSize())
                : r.groupSize() + " (" + r.groupDescription().trim() + ")";
        return String.join("\n",
                "Điểm đến: " + r.destination().trim(),
                "Số ngày: " + r.days() + " (ngày bắt đầu: " + weekday(r.startDate().getDayOfWeek()) + ")",
                "Số người: " + group,
                "Ngân sách: " + money(r.budget()) + " cho cả nhóm, chưa gồm chi phí đi đến " + r.destination().trim(),
                "Sở thích: " + String.join(", ", r.interests()),
                "Nhịp độ: " + r.pace().label(),
                "Phương tiện tại chỗ: " + blankToDash(r.localTransport()),
                "Nơi ở: " + blankToDash(r.stayArea()));
    }

    /** Message sent when the first answer could not be used. */
    public String correctionText(String problems) {
        return "Kết quả vừa rồi chưa đúng định dạng hoặc thiếu thông tin: " + problems
                + ". Hãy trả lại toàn bộ lịch trình đúng cấu trúc JSON đã quy định, không kèm chữ nào khác.";
    }

    static String weekday(DayOfWeek d) {
        return switch (d) {
            case MONDAY -> "thứ Hai";
            case TUESDAY -> "thứ Ba";
            case WEDNESDAY -> "thứ Tư";
            case THURSDAY -> "thứ Năm";
            case FRIDAY -> "thứ Sáu";
            case SATURDAY -> "thứ Bảy";
            case SUNDAY -> "Chủ nhật";
        };
    }

    static String money(long vnd) {
        return NumberFormat.getIntegerInstance(Locale.GERMANY).format(vnd) + "đ";
    }

    private static String blankToDash(String s) {
        return s == null || s.isBlank() ? "không yêu cầu" : s.trim();
    }

    private static String loadSystemInstruction() {
        try (InputStream in = new ClassPathResource(SYSTEM_PROMPT_RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("Missing " + SYSTEM_PROMPT_RESOURCE, e);
        }
    }
}
