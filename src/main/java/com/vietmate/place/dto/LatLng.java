package com.vietmate.place.dto;

/** A point on the map (WGS 84). */
public record LatLng(double latitude, double longitude) {

    /**
     * Great-circle distance in kilometers between this point and {@code other} using the Haversine formula.
     */
    public double haversineKm(LatLng other) {
        if (other == null) {
            return 0.0;
        }
        double r = 6371.0088;
        double dLat = Math.toRadians(other.latitude - this.latitude);
        double dLon = Math.toRadians(other.longitude - this.longitude);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(this.latitude))
                * Math.cos(Math.toRadians(other.latitude))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
    }
}
