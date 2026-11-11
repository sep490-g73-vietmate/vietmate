package com.vietmate.place.dto;

/**
 * One cell returned by Google Maps Routes API – Compute Route Matrix (API-04)
 * between an origin index and a destination index.
 */
public record RouteMatrixElement(
        int originIndex,
        int destinationIndex,
        int distanceMeters,
        int durationSeconds,
        double distanceKm,
        int durationMinutes
) {
    public static RouteMatrixElement of(int originIndex, int destinationIndex, int distanceMeters, int durationSeconds) {
        double km = Math.round(distanceMeters / 100.0) / 10.0;
        int minutes = Math.max(1, (int) Math.round(durationSeconds / 60.0));
        return new RouteMatrixElement(originIndex, destinationIndex, distanceMeters, durationSeconds, km, minutes);
    }
}

