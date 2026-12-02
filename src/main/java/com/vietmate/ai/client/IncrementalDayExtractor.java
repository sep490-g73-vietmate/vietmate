package com.vietmate.ai.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lightweight streaming parser that scans incoming JSON chunks from Ollama and emits each completed
 * day object inside the top-level {@code "days": [ ... ]} array as soon as its closing brace arrives.
 * This allows the UI to progressively render Day 1, Day 2, ... while the LLM is still generating later days.
 */
public class IncrementalDayExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Consumer<ParsedDayEvent> onDayParsed;
    private final StringBuilder buffer = new StringBuilder();
    private int scanPos = 0;
    private boolean insideDaysArray = false;
    private boolean arrayEnded = false;

    private boolean inObject = false;
    private int braceDepth = 0;
    private boolean inString = false;
    private boolean escaped = false;
    private int objectStart = -1;
    private int emittedCount = 0;

    public record ParsedDayEvent(int dayNumber, String theme, List<Map<String, Object>> activities) {
    }

    public IncrementalDayExtractor(Consumer<ParsedDayEvent> onDayParsed) {
        this.onDayParsed = onDayParsed;
    }

    public void feed(String chunk) {
        if (chunk == null || chunk.isEmpty() || arrayEnded) {
            return;
        }
        buffer.append(chunk);
        scan();
    }

    private void scan() {
        if (!insideDaysArray) {
            int idx = findDaysArrayStart();
            if (idx < 0) {
                return;
            }
            insideDaysArray = true;
            scanPos = idx + 1;
        }

        while (scanPos < buffer.length() && !arrayEnded) {
            char c = buffer.charAt(scanPos);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                scanPos++;
                continue;
            }

            if (c == '"') {
                inString = true;
                scanPos++;
                continue;
            }

            if (!inObject) {
                if (c == '{') {
                    inObject = true;
                    braceDepth = 1;
                    objectStart = scanPos;
                } else if (c == ']') {
                    arrayEnded = true;
                }
                scanPos++;
                continue;
            }

            if (c == '{') {
                braceDepth++;
            } else if (c == '}') {
                braceDepth--;
                if (braceDepth == 0) {
                    String dayJson = buffer.substring(objectStart, scanPos + 1);
                    inObject = false;
                    objectStart = -1;
                    emitDay(dayJson);
                }
            }
            scanPos++;
        }
    }

    private int findDaysArrayStart() {
        String s = buffer.toString();
        int keyIdx = s.indexOf("\"days\"");
        if (keyIdx < 0) {
            return -1;
        }
        int colonIdx = s.indexOf(':', keyIdx + 6);
        if (colonIdx < 0) {
            return -1;
        }
        for (int i = colonIdx + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                continue;
            }
            return c == '[' ? i : -1;
        }
        return -1;
    }

    @SuppressWarnings("unchecked")
    private void emitDay(String dayJson) {
        if (onDayParsed == null) {
            return;
        }
        try {
            Map<String, Object> dayMap = MAPPER.readValue(dayJson, new TypeReference<Map<String, Object>>() {
            });
            emittedCount++;
            int dayNum = emittedCount;
            Object rawDay = dayMap.get("day");
            if (rawDay instanceof Number n && n.intValue() > 0) {
                dayNum = n.intValue();
            }
            String theme = dayMap.get("theme") != null ? dayMap.get("theme").toString().trim() : "";
            List<Map<String, Object>> acts = new ArrayList<>();
            if (dayMap.get("activities") instanceof List<?> rawActs) {
                for (Object item : rawActs) {
                    if (item instanceof Map<?, ?> m) {
                        Map<String, Object> clean = new LinkedHashMap<>();
                        clean.put("placeName", firstNonBlank(m.get("place_name"), m.get("name"), m.get("place_id")));
                        clean.put("startTime", strOrEmpty(m.get("start_time")));
                        clean.put("endTime", strOrEmpty(m.get("end_time")));
                        clean.put("reason", strOrEmpty(m.get("reason")));
                        acts.add(clean);
                    }
                }
            }
            onDayParsed.accept(new ParsedDayEvent(dayNum, theme, acts));
        } catch (Exception ignored) {
            // Incomplete or malformed single day chunk: ignore silently, final parsePlan() handles full output.
        }
    }

    private static String firstNonBlank(Object... vals) {
        for (Object v : vals) {
            if (v != null && !v.toString().isBlank()) {
                return v.toString().trim();
            }
        }
        return "";
    }

    private static String strOrEmpty(Object v) {
        return v == null ? "" : v.toString().trim();
    }
}
