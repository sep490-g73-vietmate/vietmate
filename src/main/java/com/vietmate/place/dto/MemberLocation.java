package com.vietmate.place.dto;

import java.time.LocalDateTime;

/**
 * Position of a member on the live map (SCR-30).
 *
 * @param stale true when the position was not updated for {@code LiveLocationService.STALE_AFTER}
 *              (connection lost, phone asleep): the map greys the marker out
 * @param me    true for the viewer's own marker
 */
public record MemberLocation(Long userId, String name, double latitude, double longitude,
                             LocalDateTime updatedAt, boolean stale, boolean me) {
}
