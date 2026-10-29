package com.vietmate.account.service;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.dto.ProfilePrivacyView;
import com.vietmate.account.dto.ProfilePrivacyView.Access;
import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.ProfileFactsQuery;
import com.vietmate.account.repository.ProfileFactsQuery.Facts;
import com.vietmate.account.repository.ProfileFactsQuery.PastTrip;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.impl.ProfilePrivacyServiceImpl;
import com.vietmate.account.service.impl.UserSettingsServiceImpl;
import com.vietmate.common.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Task 2.12 (UC014, UC015) and task 2.5 (UC019). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserSettingsAndPrivacyTest {

    private static final Long OWNER = 5L;
    private static final Long VIEWER = 6L;
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 28);

    @Mock UserSettingsRepository settingsRepository;
    @Mock ProfileFactsQuery factsQuery;

    private UserSettingsServiceImpl settingsService;
    private ProfilePrivacyServiceImpl privacyService;
    private UserSettings settings;

    @BeforeEach
    void setUp() {
        settingsService = new UserSettingsServiceImpl(settingsRepository);
        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        privacyService = new ProfilePrivacyServiceImpl(factsQuery, settingsService, Optional.of(clock));
        settings = new UserSettings(OWNER);
        when(settingsRepository.findByUserId(OWNER)).thenReturn(Optional.of(settings));
        when(settingsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        facts("ACTIVE");
        when(factsQuery.pastTrips(OWNER)).thenReturn(List.of(mock(PastTrip.class)));
    }

    private void facts(String status) {
        Facts f = mock(Facts.class);
        when(f.getStatus()).thenReturn(status);
        when(f.getPhoneNumber()).thenReturn("0901234567");
        when(f.getDateOfBirth()).thenReturn(LocalDate.of(2000, 11, 2));
        when(factsQuery.facts(OWNER)).thenReturn(Optional.of(f));
    }

    // ------------------------------------------------------------------ 2.12

    @Test
    void aMissingSettingsRowIsCreatedWithTheDefaults() {
        when(settingsRepository.findByUserId(9L)).thenReturn(Optional.empty());
        when(settingsRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        UserSettings s = settingsService.settingsOf(9L);

        assertThat(s.getUserId()).isEqualTo(9L);
        assertThat(s.getProfileVisibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(s.isShowPhoneNumber()).isFalse();
        assertThat(s.isShowPastTrips()).isTrue();
        assertThat(s.isNotifyEmail()).isTrue();
    }

    @Test
    void privacyAndNotificationFormsAreSaved() {
        PrivacySettingsForm p = new PrivacySettingsForm();
        p.setProfileVisibility(ProfileVisibility.TRIP_MEMBERS);
        p.setShowPhoneNumber(true);
        p.setShowPastTrips(false);
        p.setInvitePermission(InvitePermission.NOBODY);
        settingsService.updatePrivacy(OWNER, p);

        NotificationSettingsForm n = new NotificationSettingsForm();
        n.setNotifyEmail(false);
        n.setNotifyMessage(false);
        settingsService.updateNotifications(OWNER, n);

        assertThat(settings.getProfileVisibility()).isEqualTo(ProfileVisibility.TRIP_MEMBERS);
        assertThat(settings.isShowPhoneNumber()).isTrue();
        assertThat(settings.isShowPastTrips()).isFalse();
        assertThat(settings.getInvitePermission()).isEqualTo(InvitePermission.NOBODY);
        assertThat(settings.isNotifyEmail()).isFalse();
        assertThat(settings.isNotifyMessage()).isFalse();
        assertThat(settingsService.privacyForm(OWNER).isShowPhoneNumber()).isTrue();
        assertThat(settingsService.notificationForm(OWNER).isNotifyEmail()).isFalse();
    }

    // ------------------------------------------------------------------ 2.5

    @Test
    void publicProfileShowsOnlyWhatTheUserAllows() {
        ProfilePrivacyView v = privacyService.view(OWNER, null, false);   // guest

        assertThat(v.access()).isEqualTo(Access.FULL);
        assertThat(v.phone()).isNull();          // show_phone_number = false by default
        assertThat(v.dateOfBirth()).isNull();    // show_date_of_birth = false by default
        assertThat(v.age()).isEqualTo(25);       // the age is still shown
        assertThat(v.pastTrips()).hasSize(1);    // show_past_trips = true by default

        settings.setShowPhoneNumber(true);
        settings.setShowDateOfBirth(true);
        settings.setShowPastTrips(false);
        v = privacyService.view(OWNER, VIEWER, false);
        assertThat(v.phone()).isEqualTo("0901234567");
        assertThat(v.dateOfBirth()).isEqualTo(LocalDate.of(2000, 11, 2));
        assertThat(v.pastTrips()).isNull();
    }

    @Test
    void tripMembersOnly() {
        settings.setProfileVisibility(ProfileVisibility.TRIP_MEMBERS);
        when(factsQuery.sharedTrips(OWNER, VIEWER)).thenReturn(1L);

        assertThat(privacyService.view(OWNER, VIEWER, false).access()).isEqualTo(Access.FULL);
        assertThat(privacyService.view(OWNER, 99L, false).access()).isEqualTo(Access.RESTRICTED);
        assertThat(privacyService.view(OWNER, null, false).access()).isEqualTo(Access.RESTRICTED);
    }

    @Test
    void privateProfileButTheUserAndTheAdminSeeEverything() {
        settings.setProfileVisibility(ProfileVisibility.PRIVATE);

        assertThat(privacyService.view(OWNER, VIEWER, false).access()).isEqualTo(Access.RESTRICTED);
        ProfilePrivacyView own = privacyService.view(OWNER, OWNER, false);
        assertThat(own.access()).isEqualTo(Access.FULL);
        assertThat(own.phone()).isEqualTo("0901234567");
        assertThat(privacyService.view(OWNER, 1L, true).phone()).isEqualTo("0901234567");
    }

    @Test
    void lockedAndDeactivatedAccounts() {
        facts("LOCKED");
        ProfilePrivacyView locked = privacyService.view(OWNER, VIEWER, false);
        assertThat(locked.access()).isEqualTo(Access.LOCKED);
        assertThat(locked.phone()).isNull();

        facts("DEACTIVATED");
        assertThatThrownBy(() -> privacyService.view(OWNER, VIEWER, false)).isInstanceOf(NotFoundException.class);
        assertThat(privacyService.view(OWNER, 1L, true).access()).isEqualTo(Access.FULL);   // the Admin still sees it
    }
}
