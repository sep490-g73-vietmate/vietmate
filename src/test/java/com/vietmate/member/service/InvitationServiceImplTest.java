package com.vietmate.member.service;

import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.Invitation;
import com.vietmate.member.entity.InvitationStatus;
import com.vietmate.member.entity.InvitationType;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripCriteria;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.InvitationRepository;
import com.vietmate.member.repository.TripCriteriaRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.impl.InvitationServiceImpl;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InvitationServiceImplTest {

    private static final Long OWNER = 1L;
    private static final Long GUEST = 2L;
    private static final Long TRIP = 10L;

    @Mock InvitationRepository invitationRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripCriteriaRepository criteriaRepository;
    @Mock TripPermissionService permissionService;
    @Mock ItineraryService itineraryService;
    @Mock CurrentUserService currentUserService;
    @Mock UserSettingsService settingsService;
    @Mock NotificationService notificationService;
    @Mock EmailService emailService;
    @Mock com.vietmate.history.repository.CompanionReviewRepository reviewRepository;

    private InvitationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new InvitationServiceImpl(invitationRepository, memberRepository, criteriaRepository, permissionService,
                itineraryService, currentUserService, settingsService, notificationService, emailService, reviewRepository);
        when(currentUserService.brief(OWNER)).thenReturn(new UserBrief(OWNER, "an", "An", "an@vietmate.vn", null, true));
        UserBrief guest = new UserBrief(GUEST, "binh", "Bình", "binh@vietmate.vn", null, false);
        when(currentUserService.brief(GUEST)).thenReturn(guest);
        when(currentUserService.findByUsername("binh")).thenReturn(Optional.of(guest));
        when(currentUserService.findByEmail("binh@vietmate.vn")).thenReturn(Optional.of(guest));
        when(itineraryService.brief(TRIP)).thenReturn(trip(LocalDate.now().plusDays(5), 4));
        UserSettings settings = new UserSettings(GUEST);
        settings.setInvitePermission(InvitePermission.EVERYONE);
        when(settingsService.settingsOf(GUEST)).thenReturn(settings);
        when(memberRepository.findByTripIdAndUserId(eq(TRIP), any())).thenReturn(Optional.empty());
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.empty());
    }

    private static TripBrief trip(LocalDate start, int partySize) {
        return new TripBrief(TRIP, OWNER, "Đà Lạt", "Đà Lạt", start, start.plusDays(1), TripStatus.DRAFT, false, partySize);
    }

    private static Invitation pending(InvitationType type) {
        Invitation i = new Invitation();
        i.setId(5L);
        i.setTripId(TRIP);
        i.setInviterId(OWNER);
        i.setType(type);
        i.setExpiresAt(LocalDateTime.now().plusDays(3));
        if (type == InvitationType.USER) {
            i.setInviteeId(GUEST);
        }
        return i;
    }

    @Test
    void inviteByUsernameStoresAndNotifies() {
        service.invite(TRIP, OWNER, " binh ", "Đi cùng nhé", "http://x");

        ArgumentCaptor<Invitation> saved = ArgumentCaptor.forClass(Invitation.class);
        verify(invitationRepository).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(InvitationType.USER);
        assertThat(saved.getValue().getInviteeId()).isEqualTo(GUEST);
        assertThat(saved.getValue().getExpiresAt()).isAfter(LocalDateTime.now().plusDays(6));
        assertThat(saved.getValue().getTokenHash()).isNull();
        verify(notificationService).notify(eq(GUEST), any(), anyString(), anyString(), eq("/invitations"));
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void inviteByEmailSendsALinkAndStoresOnlyTheHash() {
        when(currentUserService.findByEmail("moi@gmail.com")).thenReturn(Optional.empty());

        service.invite(TRIP, OWNER, "moi@gmail.com", null, "http://x");

        ArgumentCaptor<Invitation> saved = ArgumentCaptor.forClass(Invitation.class);
        verify(invitationRepository).save(saved.capture());
        assertThat(saved.getValue().getType()).isEqualTo(InvitationType.EMAIL);
        assertThat(saved.getValue().getTokenHash()).hasSize(64);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(eq("moi@gmail.com"), anyString(), body.capture());
        assertThat(body.getValue()).contains("http://x/invitations/").doesNotContain(saved.getValue().getTokenHash());
    }

    @Test
    void unknownUsernameIsRefused() {
        when(currentUserService.findByUsername("ai")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.invite(TRIP, OWNER, "ai", null, "http://x")).isInstanceOf(MemberRuleException.class);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void aMemberOrAPendingInviteeIsNotInvitedAgain() {
        when(permissionService.isActiveMember(TRIP, GUEST)).thenReturn(true);
        assertThatThrownBy(() -> service.invite(TRIP, OWNER, "binh", null, "http://x")).isInstanceOf(MemberRuleException.class);

        when(permissionService.isActiveMember(TRIP, GUEST)).thenReturn(false);
        when(invitationRepository.existsByTripIdAndInviteeIdAndStatus(TRIP, GUEST, InvitationStatus.PENDING)).thenReturn(true);
        assertThatThrownBy(() -> service.invite(TRIP, OWNER, "binh", null, "http://x")).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void privacySettingNobodyRefusesTheInvitation() {
        UserSettings settings = new UserSettings(GUEST);
        settings.setInvitePermission(InvitePermission.NOBODY);
        when(settingsService.settingsOf(GUEST)).thenReturn(settings);

        assertThatThrownBy(() -> service.invite(TRIP, OWNER, "binh", null, "http://x")).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void cannotInviteOnceTheTripHasStarted() {
        when(itineraryService.brief(TRIP)).thenReturn(trip(LocalDate.now(), 4));

        assertThatThrownBy(() -> service.invite(TRIP, OWNER, "binh", null, "http://x")).isInstanceOf(MemberRuleException.class);
        assertThatThrownBy(() -> service.createLink(TRIP, OWNER)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void acceptAddsTheMemberAndMakesTheItineraryATrip() {
        Invitation i = pending(InvitationType.USER);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(i));

        assertThat(service.accept(5L, GUEST)).isEqualTo(TRIP);

        verify(permissionService).addMember(TRIP, GUEST);
        verify(itineraryService).promoteToTrip(TRIP);
        assertThat(i.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(i.getRespondedAt()).isNotNull();
        verify(notificationService).notify(eq(OWNER), any(), anyString(), anyString(), anyString());
    }

    @Test
    void someoneElseCannotAnswerAnInvitation() {
        Invitation i = pending(InvitationType.USER);
        i.setInviteeId(99L);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(i));

        assertThatThrownBy(() -> service.accept(5L, GUEST)).isInstanceOf(AccessDeniedException.class);
        verify(permissionService, never()).addMember(any(), any());
    }

    @Test
    void anExpiredInvitationCannotBeAccepted() {
        Invitation i = pending(InvitationType.USER);
        i.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(i));

        assertThatThrownBy(() -> service.accept(5L, GUEST)).isInstanceOf(MemberRuleException.class);
        verify(permissionService, never()).addMember(any(), any());
    }

    @Test
    void aFullTripRefusesTheInvitation() {
        when(itineraryService.brief(TRIP)).thenReturn(trip(LocalDate.now().plusDays(5), 2));
        when(memberRepository.countActiveForUpdate(TRIP)).thenReturn(2L);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(pending(InvitationType.USER)));

        assertThatThrownBy(() -> service.accept(5L, GUEST)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void theLastOpenPlaceTakesTheTripOffThePublicList() {
        TripCriteria c = new TripCriteria(TRIP);
        c.setOpenSlots((byte) 1);
        when(criteriaRepository.findByTripId(TRIP)).thenReturn(Optional.of(c));
        when(criteriaRepository.takeSlot(TRIP)).thenReturn(1);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(pending(InvitationType.USER)));

        service.accept(5L, GUEST);

        verify(itineraryService).takeOffPublicList(TRIP);
        verify(permissionService).addMember(TRIP, GUEST);
    }

    @Test
    void aJoinLinkStaysUsableForOthersAfterSomeoneJoins() {
        String token = "tok";
        Invitation i = pending(InvitationType.LINK);
        when(invitationRepository.findByTokenHash(TokenUtil.sha256Hex(token))).thenReturn(Optional.of(i));

        assertThat(service.acceptByToken(token, GUEST)).isEqualTo(TRIP);

        verify(permissionService).addMember(TRIP, GUEST);
        assertThat(i.getStatus()).isEqualTo(InvitationStatus.PENDING);
    }

    @Test
    void someoneRemovedCannotComeBackThroughAJoinLink() {
        String token = "tok";
        when(invitationRepository.findByTokenHash(TokenUtil.sha256Hex(token))).thenReturn(Optional.of(pending(InvitationType.LINK)));
        TripMember removed = new TripMember(TRIP, GUEST, TripRole.MEMBER);
        removed.setStatus(MemberStatus.REMOVED);
        when(memberRepository.findByTripIdAndUserId(TRIP, GUEST)).thenReturn(Optional.of(removed));

        assertThatThrownBy(() -> service.acceptByToken(token, GUEST)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void anEmailInvitationIsOnlyForThatAddress() {
        String token = "tok";
        Invitation i = pending(InvitationType.EMAIL);
        i.setInviteeEmail("khac@gmail.com");
        when(invitationRepository.findByTokenHash(TokenUtil.sha256Hex(token))).thenReturn(Optional.of(i));

        assertThatThrownBy(() -> service.acceptByToken(token, GUEST)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void withdrawCancelsAnInvitationAndRevokesALink() {
        Invitation user = pending(InvitationType.USER);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(user));
        service.withdraw(TRIP, 5L, OWNER);
        assertThat(user.getStatus()).isEqualTo(InvitationStatus.CANCELLED);

        Invitation link = pending(InvitationType.LINK);
        when(invitationRepository.findById(6L)).thenReturn(Optional.of(link));
        service.withdraw(TRIP, 6L, OWNER);
        assertThat(link.getStatus()).isEqualTo(InvitationStatus.REVOKED);

        assertThatThrownBy(() -> service.withdraw(TRIP, 6L, OWNER)).isInstanceOf(MemberRuleException.class);
    }

    @Test
    void declineMarksTheInvitation() {
        Invitation i = pending(InvitationType.USER);
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(i));

        service.decline(5L, GUEST);

        assertThat(i.getStatus()).isEqualTo(InvitationStatus.DECLINED);
        verify(permissionService, never()).addMember(any(), any());
    }
}
