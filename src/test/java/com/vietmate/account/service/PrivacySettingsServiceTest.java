package com.vietmate.account.service;

import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.entity.ProfileVisibility;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.impl.UserSettingsServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PrivacySettingsServiceTest {

    @Mock
    private UserSettingsRepository userSettingsRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserSettingsServiceImpl userSettingsService;

    private User sampleUser;
    private UserSettings sampleSettings;

    @BeforeEach
    void setUp() {
        sampleUser = new User();
        sampleUser.setId(20L);
        sampleUser.setEmail("binh.tran@gmail.com");
        sampleUser.setUsername("binhtran");
        sampleUser.setFullName("Tran Thi Binh");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);

        sampleSettings = new UserSettings(sampleUser);
        sampleSettings.setId(200L);
        sampleSettings.setProfileVisibility(ProfileVisibility.TRIP_MEMBERS);
        sampleSettings.setShowPhoneNumber(true);
        sampleSettings.setShowDateOfBirth(false);
        sampleSettings.setShowPastTrips(true);
        sampleSettings.setInvitePermission(InvitePermission.TRIP_MEMBERS);
    }

    @Test
    @DisplayName("getPrivacySettings: Bản ghi đã tồn tại -> trả về form khớp dữ liệu")
    void getPrivacySettings_WhenRecordExists_ReturnsSettings() {
        when(userRepository.findByEmail("binh.tran@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(20L)).thenReturn(Optional.of(sampleSettings));

        PrivacySettingsForm form = userSettingsService.getPrivacySettings("binh.tran@gmail.com");

        assertThat(form).isNotNull();
        assertThat(form.getProfileVisibility()).isEqualTo(ProfileVisibility.TRIP_MEMBERS);
        assertThat(form.isShowPhoneNumber()).isTrue();
        assertThat(form.isShowDateOfBirth()).isFalse();
        assertThat(form.isShowPastTrips()).isTrue();
        assertThat(form.getInvitePermission()).isEqualTo(InvitePermission.TRIP_MEMBERS);
    }

    @Test
    @DisplayName("getPrivacySettings: Bản ghi chưa tồn tại -> tự động tạo bản ghi mặc định (PUBLIC, false, false, true, EVERYONE)")
    void getPrivacySettings_WhenRecordDoesNotExist_CreatesDefaultSettings() {
        when(userRepository.findByEmail("binh.tran@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(20L)).thenReturn(Optional.empty());
        when(userSettingsRepository.save(any(UserSettings.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PrivacySettingsForm form = userSettingsService.getPrivacySettings("binh.tran@gmail.com");

        assertThat(form).isNotNull();
        assertThat(form.getProfileVisibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(form.isShowPhoneNumber()).isFalse();
        assertThat(form.isShowDateOfBirth()).isFalse();
        assertThat(form.isShowPastTrips()).isTrue();
        assertThat(form.getInvitePermission()).isEqualTo(InvitePermission.EVERYONE);

        ArgumentCaptor<UserSettings> captor = ArgumentCaptor.forClass(UserSettings.class);
        verify(userSettingsRepository).save(captor.capture());
        UserSettings created = captor.getValue();
        assertThat(created.getUser()).isEqualTo(sampleUser);
        assertThat(created.getProfileVisibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(created.getInvitePermission()).isEqualTo(InvitePermission.EVERYONE);
    }

    @Test
    @DisplayName("updatePrivacySettings: Lưu chính xác từng trường (profileVisibility, 3 công tắc, invitePermission)")
    void updatePrivacySettings_SavesEachFieldCorrectly() {
        when(userRepository.findByEmail("binh.tran@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(20L)).thenReturn(Optional.of(sampleSettings));

        PrivacySettingsForm form = new PrivacySettingsForm();
        form.setProfileVisibility(ProfileVisibility.PRIVATE);
        form.setShowPhoneNumber(false);
        form.setShowDateOfBirth(true);
        form.setShowPastTrips(false);
        form.setInvitePermission(InvitePermission.NOBODY);

        userSettingsService.updatePrivacySettings("binh.tran@gmail.com", form);

        ArgumentCaptor<UserSettings> captor = ArgumentCaptor.forClass(UserSettings.class);
        verify(userSettingsRepository).save(captor.capture());
        UserSettings saved = captor.getValue();

        assertThat(saved.getProfileVisibility()).isEqualTo(ProfileVisibility.PRIVATE);
        assertThat(saved.isShowPhoneNumber()).isFalse();
        assertThat(saved.isShowDateOfBirth()).isTrue();
        assertThat(saved.isShowPastTrips()).isFalse();
        assertThat(saved.getInvitePermission()).isEqualTo(InvitePermission.NOBODY);
    }

    @Test
    @DisplayName("updatePrivacySettings: Không tìm thấy email người dùng -> ném ngoại lệ")
    void updatePrivacySettings_WhenUserNotFound_ThrowsException() {
        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());

        PrivacySettingsForm form = new PrivacySettingsForm();
        assertThatThrownBy(() -> userSettingsService.updatePrivacySettings("unknown@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Không tìm thấy người dùng");
    }
}

