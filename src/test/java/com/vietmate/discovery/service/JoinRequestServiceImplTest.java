package com.vietmate.discovery.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.discovery.dto.DiscoveryViews;
import com.vietmate.discovery.entity.JoinRequest;
import com.vietmate.discovery.entity.JoinRequestStatus;
import com.vietmate.discovery.entity.JoinRequestType;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;
import com.vietmate.discovery.repository.JoinRequestRepository;
import com.vietmate.discovery.repository.MatchProfileRepository;
import com.vietmate.discovery.repository.PublicTripQuery;
import com.vietmate.discovery.repository.TripCriteriaViewRepository;
import com.vietmate.discovery.service.impl.JoinEligibility;
import com.vietmate.discovery.service.impl.JoinRequestServiceImpl;
import com.vietmate.discovery.service.impl.MatchScoreServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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

import static com.vietmate.discovery.service.DiscoveryMessages.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** W9 4.4 – FE-05 join requests: UC051, UC023, UC024, UC108, UC109, UC110 and JOB-02 (DR-14, DR-15, GBR-03, GBR-18). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JoinRequestServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;
    private static final Long GUEST = 2L;
    private static final Long OTHER = 3L;
    private static final Long MEMBER = 4L;   // suggested someone (UC064)
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 25, 9, 0);

    @Mock JoinRequestRepository requestRepository;
    @Mock PublicTripQuery tripQuery;
    @Mock TripCriteriaViewRepository criteriaRepository;
    @Mock MatchProfileRepository profileRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock InvitationService invitationService;
    @Mock NotificationService notificationService;

    private JoinRequestServiceImpl service;
    private Trip trip;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        JoinEligibility eligibility = new JoinEligibility(memberRepository, permissionService, requestRepository);
        service = new JoinRequestServiceImpl(requestRepository, tripQuery, criteriaRepository, profileRepository,
                permissionService, userRepository, new MatchScoreServiceImpl(), eligibility, invitationService,
                notificationService, Optional.of(clock));
        trip = new Trip();
        trip.setId(TRIP);
        trip.setOwnerId(OWNER);
        trip.setTitle("Hà Giang");
        trip.setStatus(TripStatus.UPCOMING);
        trip.setPublished(true);
        trip.setPartySize((byte) 4);
        trip.setStartDate(LocalDate.of(2026, 11, 10));
        trip.setEndDate(LocalDate.of(2026, 11, 13));
        when(tripQuery.findPublic(TRIP, NOW.toLocalDate())).thenReturn(Optional.of(trip));
        when(tripQuery.findAllById(List.of(TRIP))).thenReturn(List.of(trip));
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(2)));
        when(requestRepository.save(any())).thenAnswer(inv -> {
            JoinRequest r = inv.getArgument(0);
            if (r.getId() == null) r.setId(77L);
            return r;
        });
        when(userRepository.findById(anyLong())).thenAnswer(inv -> Optional.of(user(inv.getArgument(0))));
        when(userRepository.findAllById(any())).thenAnswer(inv -> {
            Iterable<Long> ids = inv.getArgument(0);
            List<User> users = new java.util.ArrayList<>();
            ids.forEach(id -> users.add(user(id)));
            return users;
        });
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(eq(TRIP), AdditionalMatchers.not(eq(OWNER)));
    }

    private static User user(Long id) {
        User u = new User("u" + id + "@vm.vn", "user" + id, "Người " + id, "x");
        u.setId(id);
        return u;
    }

    private static TripCriteriaView slots(int n) {
        return new TripCriteriaView(TRIP, null, null, "ANY", null, null, null, null, n);
    }

    private JoinRequest pending(long id, Long userId, LocalDateTime sentAt) {
        JoinRequest r = new JoinRequest(TRIP, userId, "Cho mình đi cùng", BigDecimal.TEN);
        r.setId(id);
        r.setCreatedAt(sentAt);
        when(requestRepository.findByIdForUpdate(id, TRIP)).thenReturn(Optional.of(r));
        when(requestRepository.findByIdAndTripId(id, TRIP)).thenReturn(Optional.of(r));
        when(requestRepository.findById(id)).thenReturn(Optional.of(r));
        return r;
    }

    // ------------------------------------------------------------------ UC051

    @Nested
    @DisplayName("UC051 send a join request")
    class Send {

        @Test
        @DisplayName("a traveler sends a request: PENDING, trimmed message, % at sending saved, Trip Owner told")
        void sends() {
            when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(new TripCriteriaView(TRIP, null, null, "ANY",
                    BigDecimal.valueOf(2_000_000), BigDecimal.valueOf(3_000_000), null, "ADVENTUROUS", 2)));
            when(profileRepository.findByUserId(GUEST)).thenReturn(Optional.of(new MatchProfile(GUEST, null, null, null, null,
                    BigDecimal.valueOf(2_500_000), "ADVENTUROUS")));

            service.send(TRIP, GUEST, "  Cho mình đi cùng  ");

            ArgumentCaptor<JoinRequest> saved = ArgumentCaptor.forClass(JoinRequest.class);
            verify(requestRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(JoinRequestStatus.PENDING);
            assertThat(saved.getValue().getMessage()).isEqualTo("Cho mình đi cùng");
            assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
            assertThat(saved.getValue().getMatchScore()).isEqualByComparingTo("100");
            verify(notificationService).notify(eq(OWNER), eq(NotificationType.JOIN_REQUEST), anyString(), contains("Hà Giang"),
                    eq("/trips/10/join-requests"));
        }

        @Test
        @DisplayName("a second PENDING request, the Trip Owner or an ACTIVE member gets MSG88 (DR-14)")
        void alreadyInOrWaiting() {
            JoinRequest waiting = new JoinRequest(TRIP, GUEST, null, null);
            waiting.setCreatedAt(NOW.minusHours(5));
            when(requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(TRIP, GUEST)).thenReturn(Optional.of(waiting));
            assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).isInstanceOf(DiscoveryRuleException.class).hasMessage(MSG88_ALREADY);

            assertThatThrownBy(() -> service.send(TRIP, OWNER, null)).hasMessage(MSG88_ALREADY);

            when(memberRepository.findByTripIdAndUserId(TRIP, OTHER)).thenReturn(Optional.of(new TripMember(TRIP, OTHER, TripRole.MEMBER)));
            assertThatThrownBy(() -> service.send(TRIP, OTHER, null)).hasMessage(MSG88_ALREADY);
            verify(requestRepository, never()).save(any());
        }

        @Test
        @DisplayName("a full, started or unpublished trip gets MSG87")
        void notAccepting() {
            when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(0)));
            assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).hasMessage(MSG87_NOT_ACCEPTING);

            when(tripQuery.findPublic(TRIP, NOW.toLocalDate())).thenReturn(Optional.empty());   // started or unpublished
            assertThatThrownBy(() -> service.send(TRIP, GUEST, null)).hasMessage(MSG87_NOT_ACCEPTING);
            verify(requestRepository, never()).save(any());
        }

        @Test
        @DisplayName("a message over 500 characters gets MSG03; 500 is fine")
        void messageLength() {
            assertThatThrownBy(() -> service.send(TRIP, GUEST, "x".repeat(501))).hasMessage(MSG03_MESSAGE_TOO_LONG);
            assertThat(service.send(TRIP, GUEST, "x".repeat(500))).isEqualTo(77L);
        }

        @Test
        @DisplayName("an overdue PENDING request is closed before a new one, so there is one PENDING row")
        void overdueClosedFirst() {
            JoinRequest old = new JoinRequest(TRIP, GUEST, null, null);
            old.setCreatedAt(NOW.minusHours(80));
            when(requestRepository.findFirstByTripIdAndUserIdOrderByCreatedAtDesc(TRIP, GUEST)).thenReturn(Optional.of(old));

            service.send(TRIP, GUEST, null);

            assertThat(old.getStatus()).isEqualTo(JoinRequestStatus.EXPIRED);
            verify(requestRepository, times(2)).save(any());
        }
    }

    // ------------------------------------------------------------------ UC023, UC024

    @Nested
    @DisplayName("UC023 my requests and UC024 cancel")
    class Mine {

        @Test
        @DisplayName("UC023: my requests with status, % at sending and expiry; suggestions about me are not listed")
        void myRequests() {
            JoinRequest r = new JoinRequest(TRIP, GUEST, null, BigDecimal.valueOf(73));
            r.setId(5L);
            r.setCreatedAt(NOW.minusHours(2));
            JoinRequest suggestion = new JoinRequest(TRIP, GUEST, null, null);
            suggestion.setType(JoinRequestType.SUGGESTION);
            when(requestRepository.findByUserIdOrderByCreatedAtDesc(GUEST)).thenReturn(List.of(r, suggestion));
            when(tripQuery.findAllById(any())).thenReturn(List.of(trip));

            List<DiscoveryViews.JoinRequestView> mine = service.mine(GUEST);

            assertThat(mine).hasSize(1);
            assertThat(mine.get(0).matchScore()).isEqualTo(73);
            assertThat(mine.get(0).status()).isEqualTo(JoinRequestStatus.PENDING);
            assertThat(mine.get(0).expiresAt()).isEqualTo(NOW.minusHours(2).plusHours(72));
            assertThat(mine.get(0).tripTitle()).isEqualTo("Hà Giang");
        }

        @Test
        @DisplayName("UC023: nobody else's requests and an empty list when none were sent")
        void emptyList() {
            when(requestRepository.findByUserIdOrderByCreatedAtDesc(OTHER)).thenReturn(List.of());
            assertThat(service.mine(OTHER)).isEmpty();
        }

        @Test
        @DisplayName("UC024: the sender cancels a PENDING request; another user cannot")
        void cancel() {
            JoinRequest r = pending(5L, GUEST, NOW.minusHours(1));
            assertThatThrownBy(() -> service.cancel(5L, OWNER)).isInstanceOf(AccessDeniedException.class);
            service.cancel(5L, GUEST);
            assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.CANCELLED);
            assertThat(r.getRespondedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("UC024: a request already handled or past 72 hours gets MSG92 and keeps its status")
        void cancelHandled() {
            JoinRequest approved = pending(5L, GUEST, NOW.minusHours(1));
            approved.respond(JoinRequestStatus.APPROVED, NOW);
            assertThatThrownBy(() -> service.cancel(5L, GUEST)).hasMessage(MSG92_HANDLED);
            assertThat(approved.getStatus()).isEqualTo(JoinRequestStatus.APPROVED);

            JoinRequest old = pending(6L, GUEST, NOW.minusHours(73));
            assertThatThrownBy(() -> service.cancel(6L, GUEST)).hasMessage(MSG92_HANDLED);
            assertThat(old.getStatus()).isEqualTo(JoinRequestStatus.PENDING);
        }
    }

    // ------------------------------------------------------------------ UC108

    @Nested
    @DisplayName("UC108 Trip Owner's list")
    class OwnerList {

        @Test
        @DisplayName("waiting requests and suggestions, % computed again with today's criteria, highest first")
        void sortedByCurrentMatch() {
            when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(new TripCriteriaView(TRIP, null, null, "ANY",
                    null, null, null, "ADVENTUROUS", 2)));
            JoinRequest low = new JoinRequest(TRIP, GUEST, null, BigDecimal.valueOf(100));   // 100% when sent, 0% now
            low.setId(5L);
            low.setCreatedAt(NOW.minusHours(3));
            JoinRequest high = new JoinRequest(TRIP, OTHER, null, BigDecimal.ZERO);
            high.setId(6L);
            high.setCreatedAt(NOW.minusHours(1));
            high.setType(JoinRequestType.SUGGESTION);
            when(requestRepository.findByTripIdOrderByCreatedAtDesc(TRIP)).thenReturn(List.of(high, low));
            when(profileRepository.findByUserIdIn(any())).thenReturn(List.of(
                    new MatchProfile(GUEST, null, null, null, null, null, "RELAXED"),
                    new MatchProfile(OTHER, null, null, null, null, null, "ADVENTUROUS")));

            DiscoveryViews.TripRequests list = service.forTrip(TRIP, OWNER);

            assertThat(list.pending()).extracting(DiscoveryViews.JoinRequestView::id).containsExactly(6L, 5L);
            assertThat(list.pending()).extracting(DiscoveryViews.JoinRequestView::currentScore).containsExactly(100, 0);
            assertThat(list.pending().get(0).suggestion()).isTrue();
            assertThat(list.openSlots()).isEqualTo(2);
        }

        @Test
        @DisplayName("only the Trip Owner sees the list (MSG07 / 403); handled and overdue requests go to the history")
        void ownerOnlyAndHistory() {
            assertThatThrownBy(() -> service.forTrip(TRIP, GUEST)).isInstanceOf(AccessDeniedException.class);

            JoinRequest old = new JoinRequest(TRIP, GUEST, null, null);
            old.setId(5L);
            old.setCreatedAt(NOW.minusHours(80));
            when(requestRepository.findByTripIdOrderByCreatedAtDesc(TRIP)).thenReturn(List.of(old));
            DiscoveryViews.TripRequests list = service.forTrip(TRIP, OWNER);
            assertThat(list.pending()).isEmpty();
            assertThat(list.history()).hasSize(1);
        }
    }

    // ------------------------------------------------------------------ UC109

    @Nested
    @DisplayName("UC109 accept")
    class Accept {

        @Test
        @DisplayName("REQUEST: APPROVED, ACTIVE member, one place taken, the person told; returns the name for MSG90")
        void acceptRequest() {
            JoinRequest r = pending(5L, GUEST, NOW.minusHours(10));
            when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);

            assertThat(service.accept(TRIP, 5L, OWNER)).isEqualTo("Người 2");

            assertThat(r.getStatus()).isEqualTo(JoinRequestStatus.APPROVED);
            assertThat(r.getRespondedAt()).isEqualTo(NOW);
            verify(requestRepository).findByIdForUpdate(5L, TRIP);   // read with a write lock
            verify(permissionService).addMember(TRIP, GUEST);
            verify(criteriaRepository).takeSlot(TRIP);
            verify(notificationService).notify(eq(GUEST), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("DRAFT becomes UPCOMING with the second member; the last place unpublishes the trip (DR-12, DR-52)")
        void draftAndLastPlace() {
            trip.setStatus(TripStatus.DRAFT);
            pending(5L, GUEST, NOW.minusHours(10));
            when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(1)));
            when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);

            service.accept(TRIP, 5L, OWNER);

            assertThat(trip.getStatus()).isEqualTo(TripStatus.UPCOMING);
            assertThat(trip.isPublished()).isFalse();
        }

        @Test
        @DisplayName("open_slots = 1 and two requests: the first is approved, the second gets MSG91 and stays PENDING")
        void oneSlotTwoRequests() {
            JoinRequest first = pending(5L, GUEST, NOW.minusHours(10));
            JoinRequest second = pending(6L, OTHER, NOW.minusHours(9));
            when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(slots(1)), Optional.of(slots(0)));
            // the atomic UPDATE ... WHERE open_slots > 0 succeeds once only
            when(criteriaRepository.takeSlot(TRIP)).thenReturn(1, 0);

            service.accept(TRIP, 5L, OWNER);
            assertThatThrownBy(() -> service.accept(TRIP, 6L, OWNER)).isInstanceOf(DiscoveryRuleException.class).hasMessage(MSG91_FULL);

            assertThat(first.getStatus()).isEqualTo(JoinRequestStatus.APPROVED);
            assertThat(second.getStatus()).isEqualTo(JoinRequestStatus.PENDING);
            verify(permissionService, times(1)).addMember(eq(TRIP), anyLong());
            verify(permissionService, never()).addMember(TRIP, OTHER);
        }

        @Test
        @DisplayName("a request cancelled, decided or past 72 hours gets MSG92; nothing is taken")
        void notPending() {
            JoinRequest cancelled = pending(5L, GUEST, NOW.minusHours(1));
            cancelled.respond(JoinRequestStatus.CANCELLED, NOW);
            assertThatThrownBy(() -> service.accept(TRIP, 5L, OWNER)).hasMessage(MSG92_HANDLED);

            pending(6L, OTHER, NOW.minusHours(73));
            assertThatThrownBy(() -> service.accept(TRIP, 6L, OWNER)).hasMessage(MSG92_HANDLED);
            verify(criteriaRepository, never()).takeSlot(any());
            verify(permissionService, never()).addMember(any(), any());
        }

        @Test
        @DisplayName("the trip has started: MSG87, nobody is added")
        void started() {
            pending(5L, GUEST, NOW.minusHours(1));
            trip.setStartDate(NOW.toLocalDate());
            assertThatThrownBy(() -> service.accept(TRIP, 5L, OWNER)).hasMessage(MSG87_NOT_ACCEPTING);
            verify(permissionService, never()).addMember(any(), any());
        }

        @Test
        @DisplayName("SUGGESTION: an invitation is created, no place taken, the member who suggested is told (GBR-18)")
        void acceptSuggestion() {
            JoinRequest s = pending(5L, OTHER, NOW.minusHours(1));
            s.setType(JoinRequestType.SUGGESTION);
            org.springframework.test.util.ReflectionTestUtils.setField(s, "suggestedBy", MEMBER);

            assertThat(service.accept(TRIP, 5L, OWNER)).isEqualTo("Người 3");

            verify(invitationService).invite(TRIP, OWNER, "user3", null, null);
            assertThat(s.getStatus()).isEqualTo(JoinRequestStatus.APPROVED);
            verify(criteriaRepository, never()).takeSlot(any());
            verify(permissionService, never()).addMember(any(), any());
            verify(notificationService).notify(eq(MEMBER), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("SUGGESTION refused by the invitation rules (e.g. already invited): the message is shown, still PENDING")
        void suggestionInvitationRefused() {
            JoinRequest s = pending(5L, OTHER, NOW.minusHours(1));
            s.setType(JoinRequestType.SUGGESTION);
            doThrow(new MemberRuleException("Người này đang có lời mời chưa trả lời."))
                    .when(invitationService).invite(anyLong(), anyLong(), anyString(), any(), any());

            assertThatThrownBy(() -> service.accept(TRIP, 5L, OWNER)).isInstanceOf(DiscoveryRuleException.class)
                    .hasMessageContaining("lời mời");
            assertThat(s.getStatus()).isEqualTo(JoinRequestStatus.PENDING);
        }

        @Test
        @DisplayName("only the Trip Owner accepts or rejects")
        void ownerOnly() {
            pending(5L, GUEST, NOW.minusHours(1));
            assertThatThrownBy(() -> service.accept(TRIP, 5L, GUEST)).isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.reject(TRIP, 5L, GUEST)).isInstanceOf(AccessDeniedException.class);
        }
    }

    // ------------------------------------------------------------------ UC110

    @Nested
    @DisplayName("UC110 reject")
    class Reject {

        @Test
        @DisplayName("REJECTED with the time of the answer; the sender and, for a suggestion, the member are told")
        void reject() {
            JoinRequest s = pending(5L, OTHER, NOW.minusHours(1));
            s.setType(JoinRequestType.SUGGESTION);
            org.springframework.test.util.ReflectionTestUtils.setField(s, "suggestedBy", MEMBER);

            service.reject(TRIP, 5L, OWNER);

            assertThat(s.getStatus()).isEqualTo(JoinRequestStatus.REJECTED);
            assertThat(s.getRespondedAt()).isEqualTo(NOW);
            verify(notificationService).notify(eq(OTHER), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
            verify(notificationService).notify(eq(MEMBER), eq(NotificationType.JOIN_REQUEST), anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("a request no longer PENDING gets MSG92")
        void rejectHandled() {
            JoinRequest r = pending(5L, GUEST, NOW.minusHours(1));
            r.respond(JoinRequestStatus.CANCELLED, NOW);
            assertThatThrownBy(() -> service.reject(TRIP, 5L, OWNER)).hasMessage(MSG92_HANDLED);
            verifyNoInteractions(notificationService);
        }
    }

    @Test
    @DisplayName("JOB-02: requests older than 72 hours and of started trips expire (GBR-03, DR-16)")
    void jobExpiresRequests() {
        when(requestRepository.expireSentBefore(NOW.minusHours(72), NOW)).thenReturn(3);
        when(requestRepository.expireForStartedTrips(NOW.toLocalDate())).thenReturn(2);
        assertThat(service.expireOverdue()).isEqualTo(5);
    }
}
