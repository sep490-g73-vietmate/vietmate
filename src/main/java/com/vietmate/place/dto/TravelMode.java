package com.vietmate.place.dto;

/** Travel modes supported by the Routing & Route Matrix API (API-04). */
public enum TravelMode {
    DRIVE, TWO_WHEELER, WALK, TRANSIT;

    /** Maps to Geoapify routing mode parameter (`drive`, `motorcycle`, `walk`, `transit`). */
    public String geoapifyMode() {
        return switch (this) {
            case DRIVE -> "drive";
            case TWO_WHEELER -> "motorcycle";
            case WALK -> "walk";
            case TRANSIT -> "transit";
        };
    }

    /** Maps the mode written by the AI (WALK, TAXI, CAR, MOTORBIKE, BUS...) to a routing mode. */
    public static TravelMode fromAiMode(String mode) {
        if (mode == null) {
            return DRIVE;
        }
        return switch (mode.trim().toUpperCase()) {
            case "WALK", "WALKING" -> WALK;
            case "MOTORBIKE", "SCOOTER", "TWO_WHEELER", "BIKE" -> TWO_WHEELER;
            case "BUS", "TRAIN", "TRANSIT" -> TRANSIT;
            default -> DRIVE;
        };
    }
}
