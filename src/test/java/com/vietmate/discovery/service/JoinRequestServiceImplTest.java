package com.vietmate.discovery.service;

import com.vietmate.account.repository.UserRepository;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.JoinRequestRepository;
import com.vietmate.discovery.repository.MatchProfileRepository;
import com.vietmate.discovery.repository.PublicTripQuery;
import com.vietmate.discovery.repository.TripCriteriaViewRepository;
import com.vietmate.discovery.service.impl.JoinEligibility;
import com.vietmate.discovery.service.impl.JoinRequestServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalMatchers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JoinRequestServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;
    private static final Long GUEST = 2L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 25, 9, 0);

    @Mock JoinRequestRepository requestRepository;
    @Mock PublicTripQuery tripQuery;
    @Mock TripCriteriaViewRepository criteriaRepository;
    @Mock MatchProfileRepository profileRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock NotificationService notificationService;

    private JoinRequestServiceImpl service;
    private Trip trip;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        JoinEligibility eligibility = new JoinEligibility(memberRepository, permissionService, requestRepository);
        service = new JoinRequestServiceImpl(requestRepository, tripQuery, criteriaRepository, profileRepository,
                memberRepository, permissionService, userRepository, new TripMatchingService(), eligibility, notificationService, Optional.of(clock));
        trip = new Trip();
        trip.setId(TRIP);
        trip.setOwnerId(OWNER);
        trip.setTitle("Hà Giang");
        trip.setStatus(TripStatus.UPCOMING);
        trip.setPublished(true);
        trip.setPartySize((byte) 4);
        trip.setStartDate(LocalDate.of(2026, 11, 10));
        trip.setEndDate(LocalDate.of(2026, 11, 13));
        when(tripQuery.findPublic(TRIP)).thenReturn(Optional.of(trip));
        when(tripQuery.findAllById(List.of(TRIP))).thenReturn(List.of(trip));
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(2)));
        when(requestRepository.save(any())).thenAnswer(inv -> {
            JoinRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(77L);
            return r;
        });
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(eq(TRIP), AdditionalMatchers.not(eq(OWNER)));
    }

    private static TripCriteriaView slots(int n) {
        return new TripCriteriaView(TRIP, null, null, "ANY", null, null, null, null, n);
    }

    private JoinRequest pending(long id, LocalDateTime sentAt) {
        JoinRequest r = new JoinRequest(TRIP, GUEST, "Cho mình đi cùng", BigDecimal.TEN);
        r.setId(id);
        r.setCreatedAt(sentAt);
        when(requestRepository.findByIdAndTripId(id, TRIP)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void travelerSendsARequest() {
        service.send(TRIP, GUEST, "  Cho mình đi cùng  ");

        ArgumentCaptor<JoinRequest> saved = ArgumentCaptor.forClass(JoinRequest.class);
        verify(requestRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(JoinRequestStatus.PENDING);
        assertThat(saved.getValue().getMessage()).isEqualTo("Cho mình đi cùng");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        verify(notificationService).notify(eq(OWNER), eq(com.vietmate.notification.entity.NotificationType.JOIN_REQUEST),
                anyString(), contains("Hà Giang"), eq("/trips/10/join-requests"));
    }

    @Test
    void noDuplicatePendingRequest() {
        JoinRequest waiting = new JoinRequest(TRIP, GUEST, null, null);
        waiting.setCreatedAt(NOW.minusHours(5));
        when(requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(TRIP, GUEST)).thenReturn(Optional.of(waiting));

        assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).isInstanceOf(DiscoveryRuleException.class).hasMessageContaining("đang chờ");
        verify(requestRepository, never()).save(any());
    }

    @Test
    void anOverdueRequestIsClosedBeforeANewOne() {
        JoinRequest old = new JoinRequest(TRIP, GUEST, null, null);
        old.setCreatedAt(NOW.minusHours(80));
        when(requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(TRIP, GUEST)).thenReturn(Optional.of(old));

        service.send(TRIP, GUEST, null);

        assertThat(old.getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
        verify(requestRepository, times(2)).save(any());
    }

    @Test
    void ownersMembersAndRemovedPeopleCannotAsk() {
        assertThatThrownBy(() -> service.send(TRIP, OWNER, null)).isInstanceOf(DiscoveryRuleException.class);

        when(memberRepository.findByTripIdAndUserId(TRIP, GUEST)).thenReturn(Optional.of(new TripMember(TRIP, GUEST, TripRole.MEMBER)));
        assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).isInstanceOf(DiscoveryRuleException.class).hasMessageContaining("thành viên");

        TripMember removed = new TripMember(TRIP, GUEST, TripRole.MEMBER);
        removed.setStatus(MemberStatus.REMOVED);
        when(memberRepository.findByTripIdAndUserId(TRIP, GUEST)).thenReturn(Optional.of(removed));
        assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).isInstanceOf(DiscoveryRuleException.class).hasMessageContaining("mời khỏi");
    }

    @Test
    void aFullTripTakesNoRequest() {
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(0)));
        assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).isInstanceOf(DiscoveryRuleException.class).hasMessageContaining("đủ người");
    }

    @Test
    void ownerAcceptsAndTheMemberIsAddedWithOneSlotTaken() {
        JoinRequest r = pending(5L, NOW.minusHours(10));
        when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);

        service.accept(TRIP, 5L, OWNER);

        assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.APPROVED);
        assertThat(r.getRespondedAt()).isEqualTo(NOW);
        ArgumentCaptor<TripMember> member = ArgumentCaptor.forClass(TripMember.class);
        verify(memberRepository).save(member.capture());
        assertThat(member.getValue().getUserId()).isEqualTo(GUEST);
        assertThat(member.getValue().getStatus()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void takingTheLastPlaceUnpublishesTheTrip() {
        pending(5L, NOW.minusHours(10));
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(1)));
        when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);

        service.accept(TRIP, 5L, OWNER);

        assertThat(trip.isPublished()).isFalse();   // DR-12
    }

    @Test
    void acceptingWhenFullIsRefused() {
        JoinRequest r = pending(5L, NOW.minusHours(10));
        when(criteriaRepository.takeSlot(TRIP)).thenReturn(0);

        assertThatThrownBy(() -> service.accept(TRIP, 5L, OWNER)).isInstanceOf(DiscoveryRuleException.class);
        assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.PENDING);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void someoneWhoLeftGetsTheirRowBack() {
        pending(5L, NOW.minusHours(1));
        TripMember left = new TripMember(TRIP, GUEST, TripRole.MEMBER);
        left.setStatus(MemberStatus.LEFT);
        left.setLeftAt(NOW.minusDays(3));
        when(memberRepository.findByTripIdAndUserId(TRIP, GUEST)).thenReturn(Optional.of(left));
        when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);

        service.accept(TRIP, 5L, OWNER);

        verify(memberRepository).save(left);
        assertThat(left.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(left.getLeftAt()).isNull();
    }

    @Test
    void onlyTheOwnerDecides() {
        pending(5L, NOW.minusHours(1));
        assertThatThrownBy(() -> service.accept(TRIP, 5L, GUEST)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.reject(TRIP, 5L, GUEST)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.forTrip(TRIP, GUEST)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void anExpiredRequestCannotBeAccepted() {
        JoinRequest r = pending(5L, NOW.minusHours(73));

        assertThatThrownBy(() -> service.accept(TRIP, 5L, OWNER)).isInstanceOf(DiscoveryRuleException.class).hasMessageContaining("72");
        assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
        verify(criteriaRepository, never()).takeSlot(any());
    }

    @Test
    void onlyTheSenderCancelsAPendingRequest() {
        JoinRequest r = pending(5L, NOW.minusHours(1));
        when(requestRepository.findById(5L)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.cancel(5L, OWNER)).isInstanceOf(AccessDeniedException.class);
        service.cancel(5L, GUEST);
        assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.CANCELLED);
        assertThatThrownBy(() -> service.cancel(5L, GUEST)).isInstanceOf(DiscoveryRuleException.class);
    }

    @Test
    void jobExpiresRequestsOlderThan72Hours() {
        when(requestRepository.expireSentBefore(NOW.minusHours(72), NOW)).thenReturn(3);
        when(requestRepository.expireForStartedTrips(NOW.toLocalDate())).thenReturn(2);   // DR-16
        assertThat(service.expireOverdue()).isEqualTo(5);
    }
}
