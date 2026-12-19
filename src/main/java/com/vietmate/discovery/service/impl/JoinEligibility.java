package com.vietmate.discovery.service.impl;

import com.vietmate.discovery.service.DiscoveryMessages;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.JoinRequestRepository;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Who may ask to join a public trip. The detail page uses it to show or hide the button and
 * {@code JoinRequestServiceImpl.send} uses it to refuse, so both always agree.
 * TODO(Bắc): the member row is read with TripMemberRepository until the member module offers a lookup.
 */
@Component
public class JoinEligibility {

    private final TripMemberRepository memberRepository;
    private final TripPermissionService permissionService;
    private final JoinRequestRepository requestRepository;

    public JoinEligibility(TripMemberRepository memberRepository, TripPermissionService permissionService,
                           JoinRequestRepository requestRepository) {
        this.memberRepository = memberRepository;
        this.permissionService = permissionService;
        this.requestRepository = requestRepository;
    }

    /** Places left: the owner's open_slots when criteria exist, otherwise party size minus ACTIVE members. */
    public int openSlots(Trip trip, TripCriteriaView criteria) {
        if (criteria != null && criteria.getOpenSlots() != null) {
            return criteria.getOpenSlots();
        }
        int partySize = trip.getPartySize() == null ? 1 : trip.getPartySize();
        return (int) Math.max(0, partySize - permissionService.activeMemberCount(trip.getId()));
    }

    /** Null when the user may send a join request now, otherwise the reason shown to the user. */
    public String refusal(Trip trip, Long userId, TripCriteriaView criteria, LocalDateTime now) {
        if (userId == null) {
            return "Đăng nhập để gửi yêu cầu tham gia.";
        }
        if (userId.equals(trip.getOwnerId())) {
            return DiscoveryMessages.MSG88_ALREADY;   // the Trip Owner is in the trip (DR-14)
        }
        Optional<TripMember> member = memberRepository.findByTripIdAndUserId(trip.getId(), userId);
        if (member.isPresent() && member.get().getStatus() == MemberStatus.ACTIVE) {
            return DiscoveryMessages.MSG88_ALREADY;
        }
        if (member.isPresent() && member.get().getStatus() == MemberStatus.REMOVED) {
            return "Bạn đã bị mời khỏi chuyến đi này nên không thể gửi lại yêu cầu.";
        }
        Optional<JoinRequest> last = requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(trip.getId(), userId);
        if (last.isPresent() && last.get().getStatus() == JoinRequestStatus.PENDING && !last.get().isOverdue(now)) {
            return DiscoveryMessages.MSG88_ALREADY;   // one PENDING request per trip (DR-14)
        }
        if (openSlots(trip, criteria) <= 0) {
            return DiscoveryMessages.MSG87_NOT_ACCEPTING;
        }
        return null;
    }
}
