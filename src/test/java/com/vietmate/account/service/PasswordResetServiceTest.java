package com.vietmate.account.service;

import com.vietmate.account.entity.*;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.impl.AuthServiceImpl;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private UserRepository userRepository;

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
        sampleUser.setId(10L);
        sampleUser.setEmail("traveler@vietmate.vn");
        sampleUser.setUsername("traveler");
        sampleUser.setFullName("Nguyen Van An");
        sampleUser.setPasswordHash("old_hashed_password");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);
        sampleUser.setFailedLoginCount(3);
        sampleUser.setLockUntil(LocalDateTime.now().plusMinutes(10));
    }

    @Test
    @DisplayName("Gửi email đặt lại mật khẩu và tạo token mới khi email hợp lệ")
    void shouldSendEmailAndCreateTokenWhenValidEmail() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.countByUserAndTypeAndCreatedAtAfter(eq(sampleUser), eq(TokenType.PASSWORD_RESET), any()))
                .thenReturn(0L);
        when(authTokenRepository.findByUserAndTypeAndUsedAtIsNull(sampleUser, TokenType.PASSWORD_RESET))
                .thenReturn(Collections.emptyList());

        authService.processForgotPassword("traveler@vietmate.vn", "http://localhost:8080");

        ArgumentCaptor<AuthToken> tokenCaptor = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository).save(tokenCaptor.capture());
        AuthToken savedToken = tokenCaptor.getValue();

        assertThat(savedToken.getUser()).isEqualTo(sampleUser);
        assertThat(savedToken.getType()).isEqualTo(TokenType.PASSWORD_RESET);
        assertThat(savedToken.getTokenHash()).isNotBlank().hasSize(64);
        assertThat(savedToken.getExpiresAt()).isAfter(LocalDateTime.now().plusMinutes(25));
        assertThat(savedToken.getUsedAt()).isNull();

        verify(emailService).sendPasswordResetEmail(eq("traveler@vietmate.vn"), contains("http://localhost:8080/reset-password?token="));
    }

    @Test
    @DisplayName("Trả về thông báo trung tính khi email không tồn tại trong hệ thống (không gửi mail)")
    void shouldReturnNeutralNoticeWhenEmailDoesNotExist() {
        when(userRepository.findByEmail("nonexistent@vietmate.vn")).thenReturn(Optional.empty());

        authService.processForgotPassword("nonexistent@vietmate.vn", "http://localhost:8080");

        verify(authTokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    @DisplayName("Không gửi mail và không tạo token khi tài khoản bị khóa bởi Admin (LOCKED)")
    void shouldReturnNeutralNoticeWhenUserIsLocked() {
        sampleUser.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        authService.processForgotPassword("traveler@vietmate.vn", "http://localhost:8080");

        verify(authTokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    @DisplayName("Vẫn cho phép đặt lại mật khẩu khi tài khoản ở trạng thái DEACTIVATED")
    void shouldAllowPasswordResetWhenUserIsDeactivated() {
        sampleUser.setStatus(UserStatus.DEACTIVATED);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.countByUserAndTypeAndCreatedAtAfter(eq(sampleUser), eq(TokenType.PASSWORD_RESET), any()))
                .thenReturn(0L);

        authService.processForgotPassword("traveler@vietmate.vn", "http://localhost:8080");

        verify(authTokenRepository).save(any(AuthToken.class));
        verify(emailService).sendPasswordResetEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("Không gửi mail khi vượt quá giới hạn tần suất 3 yêu cầu trong 1 giờ")
    void shouldNotSendEmailWhenRateLimitExceeded() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.countByUserAndTypeAndCreatedAtAfter(eq(sampleUser), eq(TokenType.PASSWORD_RESET), any()))
                .thenReturn(3L);

        authService.processForgotPassword("traveler@vietmate.vn", "http://localhost:8080");

        verify(authTokenRepository, never()).save(any());
        verify(emailService, never()).sendPasswordResetEmail(anyString(), anyString());
    }

    @Test
    @DisplayName("Vô hiệu hóa các token PASSWORD_RESET cũ chưa dùng khi yêu cầu token mới")
    void shouldInvalidateOldUnusedTokensWhenNewTokenRequested() {
        AuthToken oldToken = new AuthToken(sampleUser, TokenType.PASSWORD_RESET, "old_hash", LocalDateTime.now().plusMinutes(20));
        oldToken.setUsedAt(null);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.countByUserAndTypeAndCreatedAtAfter(eq(sampleUser), eq(TokenType.PASSWORD_RESET), any()))
                .thenReturn(1L);
        when(authTokenRepository.findByUserAndTypeAndUsedAtIsNull(sampleUser, TokenType.PASSWORD_RESET))
                .thenReturn(List.of(oldToken));

        authService.processForgotPassword("traveler@vietmate.vn", "http://localhost:8080");

        assertThat(oldToken.getUsedAt()).isNotNull();
        verify(authTokenRepository).saveAll(List.of(oldToken));
        verify(authTokenRepository).save(any(AuthToken.class));
    }

    @Test
    @DisplayName("Kiểm tra token hợp lệ khi token còn hiệu lực và chưa sử dụng")
    void shouldValidateTokenSuccessfullyWhenActiveAndUnexpired() {
        String rawToken = "raw_sample_token_1234567890abcdef";
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        AuthToken token = new AuthToken(sampleUser, TokenType.PASSWORD_RESET, tokenHash, LocalDateTime.now().plusMinutes(25));
        token.setUsedAt(null);

        when(authTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        boolean isValid = authService.isPasswordResetTokenValid(rawToken);
        assertThat(isValid).isTrue();
    }

    @Test
    @DisplayName("Từ chối token khi token đã hết hạn")
    void shouldRejectExpiredToken() {
        String rawToken = "expired_token";
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        AuthToken token = new AuthToken(sampleUser, TokenType.PASSWORD_RESET, tokenHash, LocalDateTime.now().minusMinutes(5));
        token.setUsedAt(null);

        when(authTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        boolean isValid = authService.isPasswordResetTokenValid(rawToken);
        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Từ chối token khi token đã được sử dụng")
    void shouldRejectUsedToken() {
        String rawToken = "used_token";
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        AuthToken token = new AuthToken(sampleUser, TokenType.PASSWORD_RESET, tokenHash, LocalDateTime.now().plusMinutes(20));
        token.setUsedAt(LocalDateTime.now().minusMinutes(2));

        when(authTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));

        boolean isValid = authService.isPasswordResetTokenValid(rawToken);
        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Từ chối token khi chuỗi token sai không tìm thấy trong DB")
    void shouldRejectWrongTokenHash() {
        String rawToken = "wrong_token";
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        when(authTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.empty());

        boolean isValid = authService.isPasswordResetTokenValid(rawToken);
        assertThat(isValid).isFalse();
    }

    @Test
    @DisplayName("Đặt lại mật khẩu thành công: mã hóa BCrypt, đánh dấu token đã dùng, reset failed_login_count và lock_until")
    void shouldResetPasswordSuccessfullyAndClearLock() {
        String rawToken = "valid_reset_token";
        String tokenHash = TokenUtil.sha256Hex(rawToken);

        AuthToken token = new AuthToken(sampleUser, TokenType.PASSWORD_RESET, tokenHash, LocalDateTime.now().plusMinutes(20));
        token.setUsedAt(null);

        when(authTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(token));
        when(passwordEncoder.encode("NewSecret@123")).thenReturn("new_bcrypt_hash");

        authService.resetPassword(rawToken, "NewSecret@123", "NewSecret@123");

        assertThat(sampleUser.getPasswordHash()).isEqualTo("new_bcrypt_hash");
        assertThat(sampleUser.getFailedLoginCount()).isEqualTo(0);
        assertThat(sampleUser.getLockUntil()).isNull();
        assertThat(token.getUsedAt()).isNotNull();

        verify(userRepository).save(sampleUser);
        verify(authTokenRepository).save(token);
    }

    @Test
    @DisplayName("Từ chối đặt lại mật khẩu khi mật khẩu yếu theo SRS MSG12 (< 8 ký tự hoặc thiếu chữ/số)")
    void shouldRejectWeakPassword() {
        assertThatThrownBy(() -> authService.resetPassword("token", "weak1", "weak1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG12);

        assertThatThrownBy(() -> authService.resetPassword("token", "onlyletters", "onlyletters"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG12);

        assertThatThrownBy(() -> authService.resetPassword("token", "123456789", "123456789"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AuthServiceImpl.MSG12);
    }

    @Test
    @DisplayName("Từ chối đặt lại mật khẩu khi mật khẩu xác nhận không khớp")
    void shouldRejectMismatchedConfirmPassword() {
        assertThatThrownBy(() -> authService.resetPassword("token", "ValidPassword@123", "DifferentPassword@123"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không khớp");
    }
}

