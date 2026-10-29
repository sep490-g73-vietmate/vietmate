package com.vietmate.account.service;

import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.impl.AuthServiceImpl;
import com.vietmate.common.mail.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChangePasswordServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TravelProfileRepository travelProfileRepository;

    @Mock
    private AuthTokenRepository authTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private AuthServiceImpl authService;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        sampleUser = new User();
        sampleUser.setId(1L);
        sampleUser.setEmail("an.nguyen@gmail.com");
        sampleUser.setUsername("annguyen");
        sampleUser.setFullName("An Nguyen");
        sampleUser.setPasswordHash("$2a$10$oldHashedPasswordExample");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);
        sampleUser.setFailedLoginCount(0);
    }

    @Test
    @DisplayName("Đổi mật khẩu thành công: Hash mới được lưu, failed_login_count không bị đổi")
    void changePassword_Success() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Vietmate@123", "$2a$10$oldHashedPasswordExample")).thenReturn(true);
        when(passwordEncoder.matches("Vietmate@456", "$2a$10$oldHashedPasswordExample")).thenReturn(false);
        when(passwordEncoder.encode("Vietmate@456")).thenReturn("$2a$10$newHashedPasswordExample");

        ChangePasswordForm form = new ChangePasswordForm("Vietmate@123", "Vietmate@456", "Vietmate@456");

        authService.changePassword("an.nguyen@gmail.com", form);

        assertThat(sampleUser.getPasswordHash()).isEqualTo("$2a$10$newHashedPasswordExample");
        assertThat(sampleUser.getFailedLoginCount()).isEqualTo(0);
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("Đổi mật khẩu thất bại khi mật khẩu hiện tại không đúng")
    void changePassword_WrongCurrentPassword_ThrowsException() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("WrongPass123", "$2a$10$oldHashedPasswordExample")).thenReturn(false);

        ChangePasswordForm form = new ChangePasswordForm("WrongPass123", "Vietmate@456", "Vietmate@456");

        assertThatThrownBy(() -> authService.changePassword("an.nguyen@gmail.com", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu hiện tại không đúng");

        // Quy tắc: Sai mật khẩu hiện tại không được tính vào bộ đếm khóa đăng nhập
        assertThat(sampleUser.getFailedLoginCount()).isEqualTo(0);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi mật khẩu thất bại khi mật khẩu mới trùng mật khẩu cũ")
    void changePassword_SameAsOldPassword_ThrowsException() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Vietmate@123", "$2a$10$oldHashedPasswordExample")).thenReturn(true);

        ChangePasswordForm form = new ChangePasswordForm("Vietmate@123", "Vietmate@123", "Vietmate@123");

        assertThatThrownBy(() -> authService.changePassword("an.nguyen@gmail.com", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu mới phải khác mật khẩu hiện tại");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi mật khẩu thất bại khi mật khẩu xác nhận không khớp")
    void changePassword_ConfirmPasswordMismatch_ThrowsException() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Vietmate@123", "$2a$10$oldHashedPasswordExample")).thenReturn(true);
        when(passwordEncoder.matches("Vietmate@456", "$2a$10$oldHashedPasswordExample")).thenReturn(false);

        ChangePasswordForm form = new ChangePasswordForm("Vietmate@123", "Vietmate@456", "DifferentPass123");

        assertThatThrownBy(() -> authService.changePassword("an.nguyen@gmail.com", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu nhập lại không khớp");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi mật khẩu thất bại khi mật khẩu mới yếu (thiếu chữ hoa, số hoặc < 8 ký tự)")
    void changePassword_WeakNewPassword_ThrowsException() {
        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Vietmate@123", "$2a$10$oldHashedPasswordExample")).thenReturn(true);

        // Mật khẩu yếu: chỉ có chữ thường
        ChangePasswordForm form = new ChangePasswordForm("Vietmate@123", "weakpass", "weakpass");

        assertThatThrownBy(() -> authService.changePassword("an.nguyen@gmail.com", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu tối thiểu 8 ký tự, gồm ít nhất một chữ hoa, một chữ thường và một chữ số");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đổi mật khẩu thất bại khi không tìm thấy người dùng")
    void changePassword_UserNotFound_ThrowsException() {
        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());

        ChangePasswordForm form = new ChangePasswordForm("Vietmate@123", "Vietmate@456", "Vietmate@456");

        assertThatThrownBy(() -> authService.changePassword("unknown@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Không tìm thấy người dùng");

        verify(userRepository, never()).save(any());
    }
}

