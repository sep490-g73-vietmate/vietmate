package com.vietmate.itinerary.dto;

/**
 * Estimated price range of a meal / overnight card (UC041): the middle value per person ± 20 %, rounded to
 * 10.000 đ, e.g. "120.000 – 180.000 đ / người".
 */
public final class CostRange {

    /** Half width of the range shown around the middle value. */
    public static final double SPREAD = 0.20;

    private static final long STEP = 10_000L;

    private CostRange() {
    }

    /** Rounded to the nearest 10.000 đ, never below 10.000 đ for a positive amount. */
    public static long round(double amount) {
        if (amount <= 0) {
            return 0L;
        }
        return Math.max(STEP, Math.round(amount / STEP) * STEP);
    }

    public static long low(long mid) {
        return round(mid * (1 - SPREAD));
    }

    public static long high(long mid) {
        return round(mid * (1 + SPREAD));
    }

    /** "120.000 – 180.000 đ / người"; null when there is no price. */
    public static String label(long mid) {
        if (mid <= 0) {
            return null;
        }
        long lo = low(mid);
        long hi = high(mid);
        return lo == hi ? money(lo) + " đ / người" : money(lo) + " – " + money(hi) + " đ / người";
    }

    /** 120000 → "120.000". */
    public static String money(long v) {
        return String.format(java.util.Locale.ROOT, "%,d", v).replace(',', '.');
    }
}
