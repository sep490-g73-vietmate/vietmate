package com.vietmate.account.service;

import com.vietmate.common.mail.EmailService;

import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.AuthTokenRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.impl.AuthServiceImpl;
import com.vietmate.common.util.TokenUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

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
        sampleUser.setEmail("traveler@vietmate.vn");
        sampleUser.setUsername("traveler");
        sampleUser.setFullName("Nguyen Van A");
        sampleUser.setPasswordHash("hashed_pw");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);
        sampleUser.setEmailVerified(false);
    }

    // ==========================================
    // 1. ĐĂNG KÝ (UC01)
    // ==========================================

    @Test
    @DisplayName("Đăng ký thành công: tạo user, profile rỗng và token xác thực trong cùng flow")
    void testRegisterSuccess() {
        RegisterRequest request = new RegisterRequest(
                "Nguyen Van A",
                "traveler@vietmate.vn",
                "Password123",
                "Password123",
                true
        );

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        when(passwordEncoder.encode("Password123")).thenReturn("encoded_secret");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.setId(1L);
            return u;
        });

        User result = authService.register(request);

        assertThat(result).isNotNull();
        assertThat(result.getEmail()).isEqualTo("traveler@vietmate.vn");
        assertThat(result.isEmailVerified()).isFalse();

        // Kiểm tra tạo travel profile rỗng cùng flow
        verify(travelProfileRepository, times(1)).save(any(TravelProfile.class));

        // Kiểm tra tạo AuthToken type EMAIL_VERIFY
        ArgumentCaptor<AuthToken> tokenCaptor = ArgumentCaptor.forClass(AuthToken.class);
        verify(authTokenRepository, times(1)).save(tokenCaptor.capture());
        AuthToken savedToken = tokenCaptor.getValue();
        assertThat(savedToken.getType()).isEqualTo(TokenType.EMAIL_VERIFY);
        assertThat(savedToken.getExpiresAt()).isAfter(LocalDateTime.now());
        assertThat(savedToken.getTokenHash()).isNotEmpty();

        // Kiểm tra gửi email
        verify(emailService, times(1)).sendVerificationEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("Đăng ký thất bại khi email đã trùng (BR-01)")
    void testRegisterDuplicateEmail() {
        RegisterRequest request = new RegisterRequest(
                "Nguyen Van A",
                "traveler@vietmate.vn",
                "Password123",
                "Password123",
                true
        );

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Email đã được sử dụng");

        verify(userRepository, never()).save(any(User.class));
        verify(travelProfileRepository, never()).save(any(TravelProfile.class));
        verify(authTokenRepository, never()).save(any(AuthToken.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "short1A",          // ít hơn 8 ký tự
            "nouppercase123",   // không có chữ hoa
            "NOLOWERCASE123",   // không có chữ thường
            "NoNumbersHere!"    // không có số
    })
    @DisplayName("Đăng ký thất bại khi mật khẩu yếu (BR-02)")
    void testRegisterWeakPassword(String weakPassword) {
        RegisterRequest request = new RegisterRequest(
                "Nguyen Van A",
                "traveler@vietmate.vn",
                weakPassword,
                weakPassword,
                true
        );

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu phải có tối thiểu 8 ký tự");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("Đăng ký thất bại khi mật khẩu xác nhận không khớp")
    void testRegisterPasswordMismatch() {
        RegisterRequest request = new RegisterRequest(
                "Nguyen Van A",
                "traveler@vietmate.vn",
                "Password123",
                "DifferentPassword123",
                true
        );

        when(userRepository.existsByEmail("traveler@vietmate.vn")).thenReturn(false);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu xác nhận không khớp");

        verify(userRepository, never()).save(any(User.class));
    }

    // ==========================================
    // 2. XÁC THỰC EMAIL (UC02)
    // ==========================================

    @Test
    @DisplayName("Xác thực email thành công: cập nhật email_verified=true, đánh dấu used_at")
    void testVerifyEmailSuccess() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        boolean verified = authService.verifyEmail("traveler@vietmate.vn", rawOtp);

        assertThat(verified).isTrue();
        assertThat(token.getUsedAt()).isNotNull();
        assertThat(sampleUser.isEmailVerified()).isTrue();
        assertThat(sampleUser.getStatus()).isEqualTo(UserStatus.ACTIVE);

        verify(userRepository, times(1)).save(sampleUser);
        verify(authTokenRepository, times(1)).save(token);
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã sai: tăng số lần nhập sai")
    void testVerifyEmailWrongCode() {
        String correctOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(correctOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        token.setCreatedAt(LocalDateTime.now().minusMinutes(1));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", "999999"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mã không đúng hoặc đã hết hạn");

        assertThat(token.getFailedAttempts()).isEqualTo(1);
        assertThat(token.getUsedAt()).isNull();
        assertThat(sampleUser.isEmailVerified()).isFalse();
        verify(authTokenRepository, times(1)).save(token);
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã hết hạn (BR-04)")
    void testVerifyEmailExpiredCode() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken token = new AuthToken();
        token.setUser(sampleUser);
        token.setType(TokenType.EMAIL_VERIFY);
        token.setTokenHash(hashedOtp);
        token.setExpiresAt(LocalDateTime.now().minusMinutes(1)); // Đã hết hạn
        token.setCreatedAt(LocalDateTime.now().minusMinutes(16));
        token.setFailedAttempts(0);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", rawOtp))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mã không đúng hoặc đã hết hạn");

        assertThat(sampleUser.isEmailVerified()).isFalse();
    }

    @Test
    @DisplayName("Xác thực email thất bại khi mã đã dùng lại (đã có used_at)")
    void testVerifyEmailReusedCode() {
        String rawOtp = "123456";
        String hashedOtp = TokenUtil.sha256Hex(rawOtp);

        AuthToken usedToken = new AuthToken();
        usedToken.setUser(sampleUser);
        usedToken.setType(TokenType.EMAIL_VERIFY);
        usedToken.setTokenHash(hashedOtp);
        usedToken.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        usedToken.setCreatedAt(LocalDateTime.now().minusMinutes(5));
        usedToken.setUsedAt(LocalDateTime.now().minusMinutes(2)); // Đã sử dụng trước đó

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(usedToken));

        assertThatThrownBy(() -> authService.verifyEmail("traveler@vietmate.vn", rawOtp))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mã không đúng hoặc đã hết hạn");

        assertThat(sampleUser.isEmailVerified()).isFalse();
    }

    // ==========================================
    // 3. GỬI LẠI MÃ (BR-05)
    // ==========================================

    @Test
    @DisplayName("Gửi lại mã: vô hiệu hóa mã cũ và gửi mã mới")
    void testResendVerificationCodeSuccess() {
        AuthToken oldToken = new AuthToken();
        oldToken.setUser(sampleUser);
        oldToken.setType(TokenType.EMAIL_VERIFY);
        oldToken.setTokenHash("old_hash");
        oldToken.setCreatedAt(LocalDateTime.now().minusMinutes(2)); // Đã qua 2 phút (đủ cooldown 60s)
        oldToken.setUsedAt(null);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(oldToken));

        authService.resendVerificationCode("traveler@vietmate.vn");

        // Mã cũ phải được đánh dấu usedAt
        assertThat(oldToken.getUsedAt()).isNotNull();
        verify(authTokenRepository, times(1)).saveAll(any());

        // Sinh mã mới và gửi email
        verify(authTokenRepository, times(1)).save(any(AuthToken.class));
        verify(emailService, times(1)).sendVerificationEmail(eq("traveler@vietmate.vn"), anyString());
    }

    @Test
    @DisplayName("Gửi lại mã bị chặn khi chưa đủ 60 giây (Rate limiting)")
    void testResendVerificationCodeRateLimited() {
        AuthToken recentToken = new AuthToken();
        recentToken.setUser(sampleUser);
        recentToken.setType(TokenType.EMAIL_VERIFY);
        recentToken.setTokenHash("recent_hash");
        recentToken.setCreatedAt(LocalDateTime.now().minusSeconds(20)); // Mới tạo cách đây 20 giây

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(authTokenRepository.findByUserAndType(sampleUser, TokenType.EMAIL_VERIFY))
                .thenReturn(List.of(recentToken));

        assertThatThrownBy(() -> authService.resendVerificationCode("traveler@vietmate.vn"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Vui lòng chờ");

        verify(emailService, never()).sendVerificationEmail(anyString(), anyString());
    }
}
