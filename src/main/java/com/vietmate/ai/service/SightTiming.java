package com.vietmate.ai.service;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Timing facts of a sightseeing stop used when the plan is laid out and checked (UC041 – UC043):
 * how long a group usually stays, whether it needs most of a day, and whether it can be visited in the
 * evening. The place type comes from {@code places.place_type}; the name catches the well-known cases the
 * type does not tell (a night market typed MARKET, a theme park typed ATTRACTION).
 */
public final class SightTiming {

    /** Latest end of a normal day; with a late-night outing the day may run to {@link #LATE_NIGHT_END}. */
    public static final LocalTime DAY_END = LocalTime.of(22, 0);
    public static final LocalTime LATE_NIGHT_END = LocalTime.of(23, 59);
    /** A stop that starts at or after this time is an evening stop. */
    public static final LocalTime EVENING_FROM = LocalTime.of(18, 0);

    private static final Pattern EVENING_NAME = Pattern.compile(
            "\\b(cho dem|pho di bo|pho dem|night|bar|pub|beer|show|ky uc|cau rong|cau tinh yeu|cau ham|song han"
                    + "|bo song|ben ninh kieu|pho co|quang truong|ho hoan kiem|ho guom|ho xuan huong|ta hien"
                    + "|thuyen|du thuyen|den long|len den|chua cau|ho truc bach|ho tay|lang lua van phuc)\\b");
    private static final Pattern EVENING_ONLY_NAME = Pattern.compile(
            "\\b(cho dem|pho di bo|pho dem|night market|bar|pub)\\b");
    private static final Pattern FULL_DAY_NAME = Pattern.compile(
            "\\b(ba na|sun world|vinwonders|vinpearl|safari|cap treo|cu lao|hon thom|hon mun|grand world"
                    + "|fansipan|nui than tai|tam dao|cat ba|vuon quoc gia|khu du lich sinh thai)\\b");
    /** "Quảng trường Cát Bà" carries the name of the island but is a short stop, not a whole day. */
    private static final Pattern SMALL_PLACE_NAME = Pattern.compile(
            "^(quang truong|cho|pho|ben|cang|nha tho|chua|den|mieu|dinh|bao tang|cau|ga|cong vien trung tam|thi tran)\\b");
    private static final Pattern HOURS = Pattern.compile("(\\d{1,2})[:h](\\d{2})?\\s*[-–]\\s*(\\d{1,2})[:h](\\d{2})?");

    private SightTiming() {
    }

    /** Usual stay in minutes, without the travel to get there. */
    public static int typicalMinutes(String placeType, String name) {
        if (isFullDay(placeType, name)) {
            return 360;
        }
        String t = placeType == null ? "" : placeType.toUpperCase(Locale.ROOT);
        return switch (t) {
            case "RELIGIOUS_SITE" -> 50;
            case "MUSEUM" -> 80;
            case "MARKET" -> 60;
            case "PARK" -> 60;
            case "HISTORIC_SITE" -> 60;
            case "CULTURE" -> 75;
            case "BEACH" -> 120;
            case "NATURE" -> 120;
            case "TOURIST_AREA" -> 180;
            case "SPORTS" -> 120;
            default -> 75;
        };
    }

    /** A place that needs most of a day: cable car parks, islands, large theme parks. */
    public static boolean isFullDay(String placeType, String name) {
        String n = plain(name);
        return FULL_DAY_NAME.matcher(" " + n + " ").find() && !SMALL_PLACE_NAME.matcher(n).find();
    }

    /**
     * True when the place can be visited after {@link #EVENING_FROM}: a well-known evening place by name, or a
     * place whose known opening hours run to 21:00 or later. A place with unknown hours counts as daytime only.
     */
    public static boolean eveningOk(String placeType, String name, String openingHours) {
        String n = " " + plain(name) + " ";
        if (isFullDay(placeType, name)) {
            return false;
        }
        if (EVENING_NAME.matcher(n).find()) {
            return true;
        }
        LocalTime close = closingTime(openingHours);
        if (close != null) {
            return close.equals(LocalTime.MIDNIGHT) || !close.isBefore(LocalTime.of(21, 0))
                    || close.isBefore(LocalTime.of(5, 0));
        }
        // Opening hours unknown: the sources did not state them (craft villages, co-operatives, remote
        // landmarks…). Such a stop is kept for the daytime; only the well-known evening places above pass.
        return false;
    }

    /**
     * DEF-101: a place that only lives after dark (night market, walking street, bar…) by name, or one that opens
     * at 16:00 or later. It never goes into the morning or the afternoon.
     */
    public static boolean eveningOnly(String name, String openingHours) {
        if (EVENING_ONLY_NAME.matcher(" " + plain(name) + " ").find()) {
            return true;
        }
        LocalTime[] oc = openClose(openingHours);
        return oc != null && !oc[0].isBefore(LocalTime.of(16, 0));
    }

    /** Closing time from an "07:30-17:00" style text, or null when unknown. */
    public static LocalTime closingTime(String openingHours) {
        LocalTime[] oc = openClose(openingHours);
        return oc == null ? null : oc[1];
    }

    /** Opening and closing time from an "07:30-17:00" style text, or null when unknown. */
    public static LocalTime[] openClose(String openingHours) {
        if (openingHours == null || openingHours.isBlank()) {
            return null;
        }
        Matcher m = HOURS.matcher(openingHours);
        if (!m.find()) {
            return null;
        }
        try {
            LocalTime open = LocalTime.of(Integer.parseInt(m.group(1)) % 24, m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
            int ch = Integer.parseInt(m.group(3));
            int cm = m.group(4) == null ? 0 : Integer.parseInt(m.group(4));
            LocalTime close = ch >= 24 ? LocalTime.of(23, 59) : LocalTime.of(ch, cm);
            return new LocalTime[] {open, close};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Days of week when a weekly market or weekend-only attraction is open (empty set = open any day).
     * Prevents weekly highland markets ("chợ phiên") from being scheduled on non-market weekdays.
     */
    public static Set<DayOfWeek> allowedDaysOfWeek(String placeName) {
        String n = plain(placeName);
        if (n.isEmpty()) {
            return Set.of();
        }
        if (n.contains("cho phien quyet tien")) {
            return EnumSet.of(DayOfWeek.SATURDAY);
        }
        if (n.contains("cho phien dong van") || n.contains("cho phien meo vac")
                || n.contains("cho phien bac ha") || n.contains("cho phien can cau")) {
            return EnumSet.of(DayOfWeek.SUNDAY);
        }
        if (n.contains("cho phien")) {
            return EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        }
        if (n.contains("pho di bo hue") || n.contains("pham ngu lao chu van an")) {
            return EnumSet.of(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
        }
        return Set.of();
    }

    /** True when the place is open on the given calendar date (or date is unknown / place has no weekday restriction). */
    public static boolean isOpenOnDate(String placeName, LocalDate date) {
        Set<DayOfWeek> allowed = allowedDaysOfWeek(placeName);
        if (allowed.isEmpty() || date == null) {
            return true;
        }
        return allowed.contains(date.getDayOfWeek());
    }

    /** True for highland weekly morning markets that only operate in the morning (before 12:00). */
    public static boolean isMorningOnlyMarket(String placeName) {
        return plain(placeName).contains("cho phien");
    }

    /**
     * Midday closure window [start, end] for museums/temples that close for lunch break
     * (verified in ticket_hours_7dest_final_30-11.xlsx), or null when open continuously.
     */
    public static LocalTime[] noonBreak(String placeName) {
        String n = plain(placeName);
        if (n.isEmpty()) {
            return null;
        }
        if (n.contains("bao tang tinh ha giang")) {
            return new LocalTime[] {LocalTime.of(11, 0), LocalTime.of(14, 0)};
        }
        if (n.contains("bao tang quan khu 5") || n.contains("phu chu tich")) {
            return new LocalTime[] {LocalTime.of(11, 0), LocalTime.of(13, 30)};
        }
        if (n.contains("bao tang lam dong") || n.contains("nha trung bay hoang sa")
                || n.contains("nha tu phu quoc") || n.contains("chua tran quoc")
                || n.contains("bao tang ho chi minh thua thien hue")) {
            return new LocalTime[] {LocalTime.of(11, 30), LocalTime.of(13, 30)};
        }
        if (n.contains("bao tang ho chi minh")) {
            return new LocalTime[] {LocalTime.of(12, 0), LocalTime.of(14, 0)};
        }
        if (n.contains("bao tang lich su quoc gia")) {
            return new LocalTime[] {LocalTime.of(12, 0), LocalTime.of(13, 30)};
        }
        if (n.contains("chua linh phong")) {
            return new LocalTime[] {LocalTime.of(12, 0), LocalTime.of(13, 0)};
        }
        return null;
    }

    static String plain(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
    }
}
