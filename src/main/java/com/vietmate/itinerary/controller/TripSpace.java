package com.vietmate.itinerary.controller;

import com.vietmate.itinerary.entity.Activity;
import com.vietmate.itinerary.entity.ItineraryDay;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Header of the trip space shown above every page of one trip (cover, countdown, members), called from
 * itinerary/fragments/trip-nav as {@code ${@tripSpace.header(tripId)}}. Supervisor 19/11: the trip space must not look like
 * management software, so the left menu became a cover with tabs. Owner: Bắc.
 */
@Component("tripSpace")
public class TripSpace {

    private static final Logger log = LoggerFactory.getLogger(TripSpace.class);
    private static final DateTimeFormatter DM = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int TILE_ZOOM = 13;
    private static final int AVATARS = 5;

    /** One member avatar: picture when the user has one, otherwise the initial on a colour of the name. */
    public record Face(String name, String initial, String avatarUrl, int colour, boolean owner) {
    }

    /**
     * @param cover   gradient 0 – 5 from the destination (vm-cover-N)
     * @param tileUrl map tile around the first place of the itinerary, or null
     */
    public record Header(Long id, String title, String destination, String when, String countdown, String status,
                         boolean draft, int cover, String tileUrl, List<Face> faces, int memberCount, boolean owner) {

        public Header(Long id, String title, String destination, String when, String countdown, String status,
                      boolean draft, int cover, String tileUrl, List<Face> faces, int memberCount) {
            this(id, title, destination, when, countdown, status, draft, cover, tileUrl, faces, memberCount, true);
        }

        public int moreMembers() {
            return Math.max(0, memberCount - faces.size());
        }
    }

    private final TripRepository trips;
    private final TripMemberRepository members;
    private final CurrentUserService users;

    public TripSpace(TripRepository trips, TripMemberRepository members, CurrentUserService users) {
        this.trips = trips;
        this.members = members;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Header header(Long tripId) {
        try {
            Trip t = trips.findById(tripId).orElse(null);
            if (t == null) {
                return null;
            }
            List<TripMember> active = new ArrayList<>(members.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE));
            active.sort(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER).thenComparing(TripMember::getJoinedAt,
                    Comparator.nullsLast(Comparator.naturalOrder())));
            List<Face> faces = new ArrayList<>();
            for (TripMember m : active.subList(0, Math.min(AVATARS, active.size()))) {
                UserBrief u = users.brief(m.getUserId());
                String name = u.fullName() != null && !u.fullName().isBlank() ? u.fullName() : u.username();
                faces.add(new Face(name, initial(name), u.avatarUrl(), Math.floorMod(name.hashCode(), 6), m.getRole() == TripRole.OWNER));
            }
            String dest = t.getDestination() == null ? "" : t.getDestination();
            boolean isOwner = false;
            try {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.isAuthenticated() && auth.getName() != null
                        && !"anonymousUser".equals(auth.getName())) {
                    Long uid = users.findByEmail(auth.getName()).map(UserBrief::id).orElse(null);
                    isOwner = uid != null && uid.equals(t.getOwnerId());
                }
            } catch (RuntimeException ignored) {
                isOwner = false;
            }
            return new Header(t.getId(), t.getTitle(), dest, when(t), countdown(t, LocalDate.now()), status(t.getStatus()),
                    t.getStatus() == TripStatus.DRAFT, Math.floorMod(dest.hashCode(), 6), tile(t), faces, active.size(), isOwner);
        } catch (RuntimeException e) {
            log.warn("Trip header {} not available: {}", tripId, e.toString());
            return null;
        }
    }

    static String initial(String name) {
        String[] parts = name.trim().split("\\s+");
        return parts[parts.length - 1].substring(0, 1).toUpperCase();
    }

    static String when(Trip t) {
        String length = t.getDayCount() + " ngày" + (t.getNightCount() != null && t.getNightCount() > 0 ? " " + t.getNightCount() + " đêm" : "");
        if (t.getStartDate() == null) {
            return length;
        }
        return t.getStartDate().format(DM) + " – " + (t.getEndDate() != null ? t.getEndDate().format(DMY) : "") + " · " + length;
    }

    static String countdown(Trip t, LocalDate today) {
        if (t.getStatus() == TripStatus.COMPLETED) {
            return "Đã kết thúc";
        }
        if (t.getStartDate() == null) {
            return "Chưa chốt ngày đi";
        }
        long until = ChronoUnit.DAYS.between(today, t.getStartDate());
        if (until > 0) {
            return "Còn " + until + " ngày";
        }
        if (until == 0) {
            return "Khởi hành hôm nay";
        }
        long day = -until + 1;
        return day <= t.getDayCount() ? "Ngày " + day + " / " + t.getDayCount() : "Đã kết thúc";
    }

    static String status(TripStatus s) {
        return switch (s) {
            case DRAFT -> "Lịch trình nháp";
            case UPCOMING -> "Sắp đi";
            case ONGOING -> "Đang đi";
            case COMPLETED -> "Đã đi";
        };
    }

    /** Map tile (through the server proxy /map-tiles) around the first place that has coordinates. */
    static String tile(Trip t) {
        for (ItineraryDay d : t.getDays()) {
            for (Activity a : d.getActivities()) {
                if (a.getLatitude() != null && a.getLongitude() != null) {
                    double lat = a.getLatitude().doubleValue();
                    double lon = a.getLongitude().doubleValue();
                    int n = 1 << TILE_ZOOM;
                    int x = (int) Math.floor((lon + 180) / 360 * n);
                    double r = Math.toRadians(lat);
                    int y = (int) Math.floor((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * n);
                    return "/map-tiles/" + TILE_ZOOM + "/" + x + "/" + y + ".png";
                }
            }
        }
        return null;
    }
}
