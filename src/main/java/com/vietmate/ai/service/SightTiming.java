package com.vietmate.ai.service;

import java.text.Normalizer;
import java.time.LocalTime;
import java.util.Locale;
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
                    + "|thuyen|du thuyen|den long|len den|chua cau)\\b");
    private static final Pattern FULL_DAY_NAME = Pattern.compile(
            "\\b(ba na|sun world|vinwonders|vinpearl|safari|cap treo|cu lao|hon thom|hon mun|grand world"
                    + "|fansipan|nui than tai|tam dao|cat ba|vuon quoc gia|khu du lich sinh thai)\\b");
    private static final Pattern DAYTIME_NAME = Pattern.compile(
            "\\b(nui|thac|deo|dong|hang|dao|hon|rung|doi|vuon|lang|bao tang|chua|den|lang tham|thung lung"
                    + "|ruong|cao nguyen|dinh|ma pi leng|bai bien|bien)\\b");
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
        return FULL_DAY_NAME.matcher(" " + plain(name) + " ").find();
    }

    /** True when the place can be visited after {@link #EVENING_FROM}. */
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
        String t = placeType == null ? "" : placeType.toUpperCase(Locale.ROOT);
        return switch (t) {
            case "NATURE", "BEACH", "TOURIST_AREA", "MUSEUM", "RELIGIOUS_SITE", "PARK", "SPORTS",
                 "HISTORIC_SITE", "MARKET" -> false;
            default -> !DAYTIME_NAME.matcher(n).find();
        };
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
