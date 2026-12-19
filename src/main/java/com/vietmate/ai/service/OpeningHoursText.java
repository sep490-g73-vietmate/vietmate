package com.vietmate.ai.service;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the opening hours of a restaurant: "07:00-22:00" of the places table or the OpenStreetMap form that Geoapify
 * returns ("Mo-Fr 07:00-14:00,17:00-22:00; Su off"). A text that is not fully understood (seasons, holidays, "10:00+")
 * counts as unknown, so that no place is hidden because of a guess.
 */
public final class OpeningHoursText {

    private static final List<String> DAYS = List.of("mo", "tu", "we", "th", "fr", "sa", "su");
    private static final String DAY = "(?:mo|tu|we|th|fr|sa|su)";
    private static final Pattern RULE = Pattern.compile(
            "(?:(" + DAY + "(?:\\s*-\\s*" + DAY + ")?(?:\\s*,\\s*" + DAY + "(?:\\s*-\\s*" + DAY + ")?)*)\\s*:?\\s*)?(.*)");
    private static final String TIME = "\\d{1,2}:\\d{2}\\s*-\\s*\\d{1,2}:\\d{2}";
    private static final Pattern TIMES = Pattern.compile(TIME + "(?:\\s*,\\s*" + TIME + ")*");
    private static final Pattern RANGE = Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})");

    private OpeningHoursText() {
    }

    private record Range(LocalTime open, LocalTime close) {
        boolean has(LocalTime t) {
            return open.isBefore(close) ? !t.isBefore(open) && t.isBefore(close)
                    : !t.isBefore(open) || t.isBefore(close);   // past midnight, or 00:00-24:00
        }

        @Override
        public String toString() {
            return open + " – " + close;
        }
    }

    /**
     * True only when the text says that the place is closed at that time. Without a date it must be closed at that
     * time on every day of the week.
     */
    public static boolean closedAt(String hours, DayOfWeek day, LocalTime time) {
        Map<DayOfWeek, List<Range>> week = parse(hours);
        if (week == null) {
            return false;
        }
        List<DayOfWeek> days = day == null ? List.of(DayOfWeek.values()) : List.of(day);
        return days.stream().allMatch(d -> {
            List<Range> open = week.getOrDefault(d, List.of());
            return time == null ? open.isEmpty() : open.stream().noneMatch(r -> r.has(time));
        });
    }

    /** Hours shown to the user for that day ("07:00 – 22:00"); the text itself when it is not understood. */
    public static String shown(String hours, DayOfWeek day) {
        Map<DayOfWeek, List<Range>> week = parse(hours);
        if (week == null) {
            return hours;
        }
        List<Range> open = day == null
                ? week.values().stream().distinct().count() == 1 && week.size() == 7
                        ? week.get(DayOfWeek.MONDAY) : List.of()
                : week.getOrDefault(day, List.of());
        return open.isEmpty() ? null : open.stream().map(Range::toString).collect(Collectors.joining(", "));
    }

    /** Null when the text is empty or not fully understood. A later rule replaces the earlier one for its days. */
    private static Map<DayOfWeek, List<Range>> parse(String hours) {
        if (hours == null || hours.isBlank()) {
            return null;
        }
        Map<DayOfWeek, List<Range>> week = new EnumMap<>(DayOfWeek.class);
        for (String part : hours.toLowerCase(Locale.ROOT).split(";")) {
            String rule = part.trim();
            if (rule.isEmpty()) {
                continue;
            }
            Matcher m = RULE.matcher(rule);
            if (!m.matches()) {
                return null;
            }
            List<Range> open = times(m.group(2).trim());
            if (open == null) {
                return null;
            }
            for (DayOfWeek d : days(m.group(1))) {
                week.put(d, open);
            }
        }
        return week.isEmpty() ? null : week;
    }

    private static List<Range> times(String text) {
        if (text.equals("off") || text.equals("closed")) {
            return List.of();
        }
        if (text.equals("24/7")) {
            return List.of(new Range(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT));
        }
        if (!TIMES.matcher(text).matches()) {
            return null;
        }
        List<Range> out = new ArrayList<>();
        Matcher m = RANGE.matcher(text);
        while (m.find()) {
            LocalTime from = time(m.group(1), m.group(2));
            LocalTime to = time(m.group(3), m.group(4));
            if (from == null || to == null) {
                return null;
            }
            out.add(new Range(from, to));
        }
        return out;
    }

    /** 24:00 and later ("17:00-26:00" = until 02:00) are read on the next day. */
    private static LocalTime time(String h, String min) {
        int hour = Integer.parseInt(h);
        int minute = Integer.parseInt(min);
        return hour > 28 || minute > 59 ? null : LocalTime.of(hour % 24, minute);
    }

    private static List<DayOfWeek> days(String text) {
        if (text == null) {
            return List.of(DayOfWeek.values());
        }
        List<DayOfWeek> out = new ArrayList<>();
        for (String piece : text.split(",")) {
            String[] ends = piece.trim().split("\\s*-\\s*");
            int from = DAYS.indexOf(ends[0]);
            int to = DAYS.indexOf(ends[ends.length - 1]);
            for (int i = from; ; i = (i + 1) % 7) {
                out.add(DayOfWeek.of(i + 1));
                if (i == to) {
                    break;
                }
            }
        }
        return out;
    }
}
