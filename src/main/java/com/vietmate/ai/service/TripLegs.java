package com.vietmate.ai.service;

import com.vietmate.place.client.PlacesClient;
import com.vietmate.place.dto.LatLng;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * UC041: splits an AI trip into legs, one per destination.
 * <ul>
 *   <li>Two destinations typed on the form: the first one gets the first days, the second one the last
 *       {@code secondDays} days (default half of the trip, at least 1 day each).</li>
 *   <li>"Gợi ý điểm lân cận" (trips of 3 days or more, no second destination): the last day goes to the nearest
 *       well-known destination 40 – 130 km from the first one.</li>
 * </ul>
 * Every leg is planned on its own (candidates, AI, meal / overnight cards), then the legs are put together with
 * the trip's day numbers; a night is spent in the area of that day.
 */
public final class TripLegs {

    /** Destinations whose centre is known ({@link PlacesClient#knownDestinationCenter}); used for the nearby day. */
    static final List<String> KNOWN_DESTINATIONS = List.of(
            "Hà Nội", "Ninh Bình", "Hạ Long", "Hải Phòng", "Sa Pa", "Hà Giang", "Cao Bằng", "Tuyên Quang",
            "Mộc Châu", "Điện Biên", "Huế", "Đà Nẵng", "Hội An", "Quảng Bình", "Quy Nhơn", "Phú Yên", "Nha Trang",
            "Đà Lạt", "Buôn Ma Thuột", "Gia Lai", "Phan Thiết", "Vũng Tàu", "TP. Hồ Chí Minh", "Cần Thơ", "Phú Quốc");

    /** A nearby day must be at least this far away (closer places are already in the destination's own area). */
    static final double NEARBY_MIN_KM = 40.0;
    /** ... and at most this far away, so the drive stays about 2 – 3 hours. */
    static final double NEARBY_MAX_KM = 130.0;
    public static final int NEARBY_MIN_DAYS = 3;

    /** One leg: destination, first and last trip day (1-based, inclusive) and the nights spent there. */
    public record Leg(String destination, int firstDay, int lastDay, int nights) {
        public int days() {
            return lastDay - firstDay + 1;
        }
    }

    private TripLegs() {
    }

    /**
     * Legs of the trip. Throws {@link AiRuleException} when the second destination cannot be used.
     *
     * @param totalNights nights of the whole trip; night n belongs to day n
     */
    public static List<Leg> split(String destination, String secondDestination, Integer secondDays,
                                  boolean nearbyDay, int totalDays, int totalNights) {
        String first = destination == null ? "" : destination.trim();
        String second = StringUtils.hasText(secondDestination) ? secondDestination.trim() : null;
        if (second != null && plain(second).equals(plain(first))) {
            throw new AiRuleException("Điểm đến thứ hai phải khác điểm đến thứ nhất.");
        }
        if (second != null && totalDays < 2) {
            throw new AiRuleException("Chuyến có hai điểm đến cần ít nhất 2 ngày.");
        }
        if (second == null && nearbyDay && totalDays >= NEARBY_MIN_DAYS) {
            second = nearestNeighbour(first).orElse(null);
            secondDays = 1;
        }
        if (second == null) {
            return List.of(new Leg(first, 1, totalDays, Math.min(totalNights, totalDays)));
        }
        int tail = secondDays == null ? Math.max(1, totalDays / 2) : secondDays;
        if (tail < 1 || tail > totalDays - 1) {
            throw new AiRuleException("Số ngày ở điểm đến thứ hai phải từ 1 đến " + (totalDays - 1) + ".");
        }
        int split = totalDays - tail;
        int nightsFirst = Math.min(totalNights, split);
        int nightsSecond = Math.max(0, totalNights - split);
        return List.of(new Leg(first, 1, split, nightsFirst), new Leg(second, split + 1, totalDays, nightsSecond));
    }

    /** Nearest known destination 40 – 130 km from {@code destination}. */
    public static Optional<String> nearestNeighbour(String destination) {
        LatLng centre = PlacesClient.knownDestinationCenter(destination);
        if (centre == null) {
            return Optional.empty();
        }
        String own = plain(destination);
        String best = null;
        double bestKm = Double.MAX_VALUE;
        for (String name : KNOWN_DESTINATIONS) {
            if (own.contains(plain(name)) || plain(name).contains(own)) {
                continue;
            }
            LatLng c = PlacesClient.knownDestinationCenter(name);
            if (c == null) {
                continue;
            }
            double km = centre.haversineKm(c);
            if (km >= NEARBY_MIN_KM && km <= NEARBY_MAX_KM && km < bestKm) {
                best = name;
                bestKm = km;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Name of the drive card put in front of the first day of a later leg. */
    public static String transferCardName(String from, String to) {
        return "Di chuyển " + from + " → " + to;
    }

    public static boolean isTransferCard(String name) {
        return name != null && name.startsWith("Di chuyển ") && name.contains(" → ");
    }

    /** Straight-line distance between the centres of two destinations, or -1 when one is unknown. */
    public static double distanceKm(String from, String to) {
        LatLng a = PlacesClient.knownDestinationCenter(from);
        LatLng b = PlacesClient.knownDestinationCenter(to);
        return a == null || b == null ? -1 : a.haversineKm(b);
    }

    /** Trip destination shown everywhere: "Hà Nội – Ninh Bình", or the only destination. */
    public static String label(List<Leg> legs) {
        List<String> names = new ArrayList<>();
        for (Leg l : legs) {
            if (!names.contains(l.destination())) {
                names.add(l.destination());
            }
        }
        return String.join(" – ", names);
    }

    static String plain(String s) {
        if (s == null) {
            return "";
        }
        String n = Normalizer.normalize(s.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd');
        return n.replaceAll("^(tp\\.?|thanh pho|tinh)\\s+", "").replaceAll("\\s+", " ");
    }
}
