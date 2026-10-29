package com.vietmate.account.service;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.entity.*;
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
class UserSettingsServiceTest {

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
        sampleUser.setId(10L);
        sampleUser.setEmail("an.nguyen@gmail.com");
        sampleUser.setUsername("annguyen");
        sampleUser.setFullName("Nguyen Van An");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);

        sampleSettings = new UserSettings(sampleUser);
        sampleSettings.setId(100L);
        sampleSettings.setProfileVisibility(ProfileVisibility.PUBLIC);
        sampleSettings.setInvitePermission(InvitePermission.EVERYONE);
        sampleSettings.setNotifyInApp(true);
        sampleSettings.setNotifyEmail(true);
        sampleSettings.setNotifyTrip(true);
        sampleSettings.setNotifyInvitation(true);
        sampleSettings.setNotifyJoinRequest(true);
        sampleSettings.setNotifyReview(true);
        sampleSettings.setNotifyMessage(true);
        sampleSettings.setNotifyExpense(true);
    }

    @Test
    @DisplayName("getNotificationSettings: Đã có bản ghi settings -> trả về form khớp dữ liệu")
    void getNotificationSettings_WhenRecordExists_ReturnsSettings() {
        sampleSettings.setNotifyEmail(false);
        sampleSettings.setNotifyExpense(false);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        NotificationSettingsForm form = userSettingsService.getNotificationSettings("an.nguyen@gmail.com");

        assertThat(form).isNotNull();
        assertThat(form.isNotifyInApp()).isTrue();
        assertThat(form.isNotifyEmail()).isFalse();
        assertThat(form.isNotifyTrip()).isTrue();
        assertThat(form.isNotifyExpense()).isFalse();
    }

    @Test
    @DisplayName("getNotificationSettings: Chưa có bản ghi settings -> tự động tạo bản ghi mặc định (tất cả true)")
    void getNotificationSettings_WhenRecordDoesNotExist_CreatesDefaultSettings() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.empty());
        when(userSettingsRepository.save(any(UserSettings.class))).thenAnswer(invocation -> invocation.getArgument(0));

        NotificationSettingsForm form = userSettingsService.getNotificationSettings("an.nguyen@gmail.com");

        assertThat(form).isNotNull();
        assertThat(form.isNotifyInApp()).isTrue();
        assertThat(form.isNotifyEmail()).isTrue();
        assertThat(form.isNotifyTrip()).isTrue();
        assertThat(form.isNotifyInvitation()).isTrue();
        assertThat(form.isNotifyJoinRequest()).isTrue();
        assertThat(form.isNotifyReview()).isTrue();
        assertThat(form.isNotifyMessage()).isTrue();
        assertThat(form.isNotifyExpense()).isTrue();

        ArgumentCaptor<UserSettings> captor = ArgumentCaptor.forClass(UserSettings.class);
        verify(userSettingsRepository).save(captor.capture());
        UserSettings created = captor.getValue();
        assertThat(created.getUser()).isEqualTo(sampleUser);
        assertThat(created.getProfileVisibility()).isEqualTo(ProfileVisibility.PUBLIC);
        assertThat(created.getInvitePermission()).isEqualTo(InvitePermission.EVERYONE);
    }

    @Test
    @DisplayName("updateNotificationSettings: Lưu chính xác từng công tắc (kênh và 6 loại thông báo)")
    void updateNotificationSettings_SavesEachToggleCorrectly() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        NotificationSettingsForm form = new NotificationSettingsForm();
        form.setNotifyInApp(false);
        form.setNotifyEmail(true);
        form.setNotifyTrip(false);
        form.setNotifyInvitation(true);
        form.setNotifyJoinRequest(false);
        form.setNotifyReview(true);
        form.setNotifyMessage(false);
        form.setNotifyExpense(true);

        userSettingsService.updateNotificationSettings("an.nguyen@gmail.com", form);

        ArgumentCaptor<UserSettings> captor = ArgumentCaptor.forClass(UserSettings.class);
        verify(userSettingsRepository).save(captor.capture());
        UserSettings saved = captor.getValue();

        assertThat(saved.isNotifyInApp()).isFalse();
        assertThat(saved.isNotifyEmail()).isTrue();
        assertThat(saved.isNotifyTrip()).isFalse();
        assertThat(saved.isNotifyInvitation()).isTrue();
        assertThat(saved.isNotifyJoinRequest()).isFalse();
        assertThat(saved.isNotifyReview()).isTrue();
        assertThat(saved.isNotifyMessage()).isFalse();
        assertThat(saved.isNotifyExpense()).isTrue();
    }

    @Test
    @DisplayName("updateNotificationSettings: Không tìm thấy email người dùng -> ném ngoại lệ")
    void updateNotificationSettings_WhenUserNotFound_ThrowsException() {
        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());

        NotificationSettingsForm form = new NotificationSettingsForm();
        assertThatThrownBy(() -> userSettingsService.updateNotificationSettings("unknown@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Không tìm thấy người dùng");
    }

    @Test
    @DisplayName("allows: User không tồn tại -> trả về false")
    void allows_WhenUserDoesNotExist_ReturnsFalse() {
        when(userSettingsRepository.findByUserId(999L)).thenReturn(Optional.empty());
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        boolean result = userSettingsService.allows(999L, NotificationCategory.TRIP, NotificationChannel.IN_APP);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("allows: User tồn tại nhưng chưa có bảng settings -> mặc định cho phép (true)")
    void allows_WhenSettingsMissing_UserExists_DefaultsReturnTrue() {
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.empty());
        when(userRepository.findById(10L)).thenReturn(Optional.of(sampleUser));

        boolean result = userSettingsService.allows(10L, NotificationCategory.MESSAGE, NotificationChannel.IN_APP);

        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("allows: Kênh IN_APP bị tắt -> trả về false dù loại thông báo TRIP đang bật")
    void allows_WhenInAppDisabled_ReturnsFalseForInAppEvenIfCategoryEnabled() {
        sampleSettings.setNotifyInApp(false);
        sampleSettings.setNotifyTrip(true);
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        boolean inAppResult = userSettingsService.allows(10L, NotificationCategory.TRIP, NotificationChannel.IN_APP);
        boolean emailResult = userSettingsService.allows(10L, NotificationCategory.TRIP, NotificationChannel.EMAIL);

        assertThat(inAppResult).isFalse();
        assertThat(emailResult).isTrue();
    }

    @Test
    @DisplayName("allows: Kênh EMAIL bị tắt -> trả về false dù loại thông báo INVITATION đang bật")
    void allows_WhenEmailDisabled_ReturnsFalseForEmailEvenIfCategoryEnabled() {
        sampleSettings.setNotifyInApp(true);
        sampleSettings.setNotifyEmail(false);
        sampleSettings.setNotifyInvitation(true);
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        boolean inAppResult = userSettingsService.allows(10L, NotificationCategory.INVITATION, NotificationChannel.IN_APP);
        boolean emailResult = userSettingsService.allows(10L, NotificationCategory.INVITATION, NotificationChannel.EMAIL);

        assertThat(inAppResult).isTrue();
        assertThat(emailResult).isFalse();
    }

    @Test
    @DisplayName("allows: Loại thông báo EXPENSE bị tắt -> trả về false trên cả hai kênh dù kênh đang bật")
    void allows_WhenCategoryDisabled_ReturnsFalseEvenIfChannelEnabled() {
        sampleSettings.setNotifyInApp(true);
        sampleSettings.setNotifyEmail(true);
        sampleSettings.setNotifyExpense(false);
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        boolean inAppResult = userSettingsService.allows(10L, NotificationCategory.EXPENSE, NotificationChannel.IN_APP);
        boolean emailResult = userSettingsService.allows(10L, NotificationCategory.EXPENSE, NotificationChannel.EMAIL);

        assertThat(inAppResult).isFalse();
        assertThat(emailResult).isFalse();
    }

    @Test
    @DisplayName("allows: Cả kênh và loại thông báo đều bật -> trả về true cho từng danh mục")
    void allows_WhenBothChannelAndCategoryEnabled_ReturnsTrue() {
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        assertThat(userSettingsService.allows(10L, NotificationCategory.TRIP, NotificationChannel.IN_APP)).isTrue();
        assertThat(userSettingsService.allows(10L, NotificationCategory.INVITATION, NotificationChannel.IN_APP)).isTrue();
        assertThat(userSettingsService.allows(10L, NotificationCategory.JOIN_REQUEST, NotificationChannel.IN_APP)).isTrue();
        assertThat(userSettingsService.allows(10L, NotificationCategory.REVIEW, NotificationChannel.IN_APP)).isTrue();
        assertThat(userSettingsService.allows(10L, NotificationCategory.MESSAGE, NotificationChannel.IN_APP)).isTrue();
        assertThat(userSettingsService.allows(10L, NotificationCategory.EXPENSE, NotificationChannel.IN_APP)).isTrue();
    }

    @Test
    @DisplayName("allows: Phương thức truyền chuỗi String -> phân tích đúng và xử lý an toàn khi chuỗi sai")
    void allows_StringOverload_ParsesCorrectlyAndHandlesInvalidStrings() {
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        assertThat(userSettingsService.allows(10L, "trip", "in_app")).isTrue();
        assertThat(userSettingsService.allows(10L, "MESSAGE", "EMAIL")).isTrue();

        // Sai tên danh mục hoặc kênh
        assertThat(userSettingsService.allows(10L, "INVALID_CAT", "EMAIL")).isFalse();
        assertThat(userSettingsService.allows(10L, "TRIP", "SMS")).isFalse();
        assertThat(userSettingsService.allows(10L, (String) null, "EMAIL")).isFalse();
    }

    @Test
    @DisplayName("allows: Kiểm tra theo Email -> tìm đúng user và trả về kết quả")
    void allows_EmailOverload_ValidEmail_ReturnsCorrectBoolean() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(userSettingsRepository.findByUserId(10L)).thenReturn(Optional.of(sampleSettings));

        assertThat(userSettingsService.allows("an.nguyen@gmail.com", NotificationCategory.REVIEW, NotificationChannel.IN_APP)).isTrue();

        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());
        assertThat(userSettingsService.allows("unknown@vietmate.vn", NotificationCategory.REVIEW, NotificationChannel.IN_APP)).isFalse();
    }
}

