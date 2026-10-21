package com.vietmate.ai.service;

import com.vietmate.ai.dto.ItineraryDraft;
import com.vietmate.ai.dto.ItineraryDraft.ActivityPlan;
import com.vietmate.ai.dto.ItineraryDraft.DayPlan;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns Gemini's text into an {@link ItineraryDraft} and checks its structure (not its feasibility):
 * valid JSON, the requested number of days numbered 1..n, every activity with a place and
 * a valid "HH:mm" start before its end, no negative cost.
 */
@Component
public class ItineraryDraftParser {

    private final JsonMapper mapper = JsonMapper.builder().build();

    public ItineraryDraft parse(String text, int expectedDays) {
        ItineraryDraft draft;
        try {
            draft = mapper.readValue(extractJson(text), ItineraryDraft.class);
        } catch (JacksonException e) {
            throw new InvalidAiOutputException(List.of("không đọc được JSON (" + e.getOriginalMessage() + ")"));
        }
        List<String> problems = validate(draft, expectedDays);
        if (!problems.isEmpty()) {
            throw new InvalidAiOutputException(problems);
        }
        return draft;
    }

    /** Removes ```json fences or text around the object, which models sometimes add. */
    public static String extractJson(String text) {
        if (text == null) {
            return "";
        }
        int first = text.indexOf('{');
        int last = text.lastIndexOf('}');
        return first >= 0 && last > first ? text.substring(first, last + 1) : text.trim();
    }

    static List<String> validate(ItineraryDraft draft, int expectedDays) {
        List<String> problems = new ArrayList<>();
        if (draft.days().size() != expectedDays) {
            problems.add("cần " + expectedDays + " ngày nhưng có " + draft.days().size() + " ngày");
        }
        for (int i = 0; i < draft.days().size(); i++) {
            DayPlan day = draft.days().get(i);
            if (day.day() != i + 1) {
                problems.add("ngày thứ " + (i + 1) + " được đánh số " + day.day());
            }
            if (day.activities().isEmpty()) {
                problems.add("ngày " + (i + 1) + " không có hoạt động");
            }
            for (int j = 0; j < day.activities().size(); j++) {
                String where = "ngày " + (i + 1) + ", hoạt động " + (j + 1);
                ActivityPlan a = day.activities().get(j);
                if (a.place() == null || a.place().isBlank()) {
                    problems.add(where + ": thiếu tên địa điểm");
                }
                LocalTime start = time(a.start());
                LocalTime end = time(a.end());
                if (start == null || end == null) {
                    problems.add(where + ": giờ phải theo dạng HH:mm");
                } else if (!end.isAfter(start)) {
                    problems.add(where + ": giờ kết thúc phải sau giờ bắt đầu");
                }
                if (a.estimatedCost() != null && a.estimatedCost() < 0) {
                    problems.add(where + ": chi phí âm");
                }
            }
        }
        return problems;
    }

    static LocalTime time(String hhmm) {
        if (hhmm == null || !hhmm.matches("\\d{2}:\\d{2}")) {
            return null;
        }
        try {
            return LocalTime.parse(hhmm);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
