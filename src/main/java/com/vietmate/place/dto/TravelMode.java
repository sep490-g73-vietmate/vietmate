package com.vietmate.place.dto;

/** Travel modes understood by Routes API. */
public enum TravelMode {
    DRIVE, TWO_WHEELER, WALK, TRANSIT;

    /** Maps the mode written by the AI (WALK, TAXI, CAR, MOTORBIKE, BUS...) to a Routes API mode. */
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
