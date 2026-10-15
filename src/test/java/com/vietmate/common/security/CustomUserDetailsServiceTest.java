package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CustomUserDetailsService userDetailsService;

    private User activeUser;

    @BeforeEach
    void setUp() {
        activeUser = new User();
        activeUser.setId(1L);
        activeUser.setEmail("traveler@vietmate.vn");
        activeUser.setUsername("traveler");
        activeUser.setPasswordHash("$2a$10$hashedPasswordHere");
        activeUser.setRole(UserRole.TRAVELER);
        activeUser.setStatus(UserStatus.ACTIVE);
        activeUser.setEmailVerified(true);
        activeUser.setFailedLoginCount(0);
    }

    @Test
    @DisplayName("Tải thông tin người dùng thành công khi tài khoản hợp lệ")
    void testLoadUserByUsernameSuccess() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(activeUser));

        UserDetails userDetails = userDetailsService.loadUserByUsername("traveler@vietmate.vn");

        assertThat(userDetails).isNotNull();
        assertThat(userDetails.getUsername()).isEqualTo("traveler@vietmate.vn");
        assertThat(userDetails.getPassword()).isEqualTo("$2a$10$hashedPasswordHere");
        assertThat(userDetails.getAuthorities()).anyMatch(a -> a.getAuthority().equals("ROLE_TRAVELER"));
    }

    @Test
    @DisplayName("Tải thông tin thất bại khi không tìm thấy email")
    void testLoadUserByUsernameNotFound() {
        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("unknown@vietmate.vn"))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("Email hoặc mật khẩu không chính xác");
    }

    @Test
    @DisplayName("Chặn đăng nhập khi tài khoản chưa xác thực email (BR-03 & BR-07)")
    void testLoadUserUnverifiedEmail() {
        activeUser.setEmailVerified(false);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("traveler@vietmate.vn"))
                .isInstanceOf(DisabledException.class)
                .hasMessageStartingWith("UNVERIFIED:");
    }

    @Test
    @DisplayName("Chặn đăng nhập khi tài khoản bị khóa / BANNED (BR-07)")
    void testLoadUserBannedAccount() {
        activeUser.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("traveler@vietmate.vn"))
                .isInstanceOf(DisabledException.class)
                .hasMessageStartingWith("BANNED:");
    }

    @Test
    @DisplayName("Chặn đăng nhập khi tài khoản đang trong thời gian bị tạm khóa (brute-force)")
    void testLoadUserTemporarilyLocked() {
        activeUser.setLockUntil(LocalDateTime.now().plusMinutes(10));
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(activeUser));

        assertThatThrownBy(() -> userDetailsService.loadUserByUsername("traveler@vietmate.vn"))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("tạm khóa");
    }

    @Test
    @DisplayName("Tự động mở khóa khi đã qua thời gian tạm khóa")
    void testLoadUserAutoUnlockExpiredLock() {
        activeUser.setLockUntil(LocalDateTime.now().minusMinutes(2)); // Đã hết hạn khóa
        activeUser.setFailedLoginCount(5);

        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(activeUser));

        UserDetails userDetails = userDetailsService.loadUserByUsername("traveler@vietmate.vn");

        assertThat(userDetails).isNotNull();
        assertThat(activeUser.getLockUntil()).isNull();
        assertThat(activeUser.getFailedLoginCount()).isEqualTo(0);
        verify(userRepository, times(1)).save(activeUser);
    }
}
