package com.vietmate.ai.eval;

import com.vietmate.ai.dto.ItineraryRequest;
import com.vietmate.ai.dto.Pace;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Converts one row of the AI test-case sheet into an {@link ItineraryRequest}.
 * Columns: id, destination, days, startDate (yyyy-MM-dd or dd/MM/yyyy), groupSize, groupDescription,
 * budget, interests (separated by ";" or ","), pace (chậm / vừa / nhanh), localTransport, stayArea.
 */
public final class TestCaseMapper {

    public static final List<String> COLUMNS = List.of("id", "destination", "days", "startdate", "groupsize",
            "groupdescription", "budget", "interests", "pace", "localtransport", "stayarea");

    private TestCaseMapper() {
    }

    public static ItineraryRequest toRequest(Map<String, String> row) {
        return new ItineraryRequest(
                required(row, "destination"),
                Integer.parseInt(required(row, "days").trim()),
                date(required(row, "startdate")),
                Integer.parseInt(required(row, "groupsize").trim()),
                row.getOrDefault("groupdescription", ""),
                Long.parseLong(required(row, "budget").replaceAll("[^0-9]", "")),
                Arrays.stream(required(row, "interests").split("[;,]")).map(String::trim).filter(s -> !s.isEmpty()).toList(),
                Pace.parse(row.get("pace")),
                row.getOrDefault("localtransport", ""),
                row.getOrDefault("stayarea", ""));
    }

    static LocalDate date(String value) {
        String v = value.trim();
        return v.contains("/") ? LocalDate.parse(v, DateTimeFormatter.ofPattern("d/M/yyyy")) : LocalDate.parse(v);
    }

    private static String required(Map<String, String> row, String column) {
        String v = row.get(column);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("Missing column \"" + column + "\" in test case " + row.get("id"));
        }
        return v;
    }
}
