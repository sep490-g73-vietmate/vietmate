package com.vietmate.account.service;

import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.impl.AccountLifecycleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountLifecycleServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AccountLifecycleServiceImpl service;

    private User sampleUser;

    @BeforeEach
    void setUp() {
        sampleUser = new User();
        sampleUser.setId(10L);
        sampleUser.setEmail("traveler@vietmate.vn");
        sampleUser.setUsername("traveler");
        sampleUser.setFullName("Nguyen Van An");
        sampleUser.setPasswordHash("$2a$10$hashedPasswordSample");
        sampleUser.setRole(UserRole.TRAVELER);
        sampleUser.setStatus(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("canDeactivate trả về false khi người dùng đang là chủ chuyến của chuyến đi chưa hoàn thành")
    void canDeactivate_WhenOwnerOfUnfinishedTrip_ReturnsFalse() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(List.of(new OwnedTripDto(1L, "Đà Lạt", "ONGOING", "Đà Lạt")));

        boolean canDeactivate = service.canDeactivate("traveler@vietmate.vn");

        assertThat(canDeactivate).isFalse();
    }

    @Test
    @DisplayName("canDeactivate trả về true khi người dùng không là chủ chuyến của chuyến chưa hoàn thành nào")
    void canDeactivate_WhenNoUnfinishedTrip_ReturnsTrue() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(Collections.emptyList());

        boolean canDeactivate = service.canDeactivate("traveler@vietmate.vn");

        assertThat(canDeactivate).isTrue();
    }

    @Test
    @DisplayName("Từ chối vô hiệu hóa khi người dùng đang làm chủ chuyến đi chưa hoàn thành (GBR-11)")
    void deactivateAccount_BlockedWhenOwnerOfUnfinishedTrip_ThrowsIllegalStateException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(List.of(new OwnedTripDto(1L, "Đà Lạt", "ONGOING", "Đà Lạt")));

        assertThatThrownBy(() -> service.deactivateAccount("traveler@vietmate.vn", "Vietmate@123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("chủ chuyến của chuyến đi chưa hoàn thành");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối vô hiệu hóa khi mật khẩu xác nhận không chính xác")
    void deactivateAccount_WrongPassword_ThrowsIllegalArgumentException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(Collections.emptyList());
        when(passwordEncoder.matches("WrongPassword", "$2a$10$hashedPasswordSample")).thenReturn(false);

        assertThatThrownBy(() -> service.deactivateAccount("traveler@vietmate.vn", "WrongPassword"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Mật khẩu không chính xác");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Vô hiệu hóa thành công: cập nhật status = DEACTIVATED, deactivated_at = now")
    void deactivateAccount_Success_UpdatesStatusAndDeactivatedAt() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(10L)))
                .thenReturn(Collections.emptyList());
        when(passwordEncoder.matches("Vietmate@123", "$2a$10$hashedPasswordSample")).thenReturn(true);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User result = service.deactivateAccount("traveler@vietmate.vn", "Vietmate@123");

        assertThat(result.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
        assertThat(result.getDeactivatedAt()).isNotNull();
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("Từ chối vô hiệu hóa khi tài khoản bị khóa bởi Admin (LOCKED)")
    void deactivateAccount_WhenLocked_ThrowsIllegalStateException() {
        sampleUser.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        assertThatThrownBy(() -> service.deactivateAccount("traveler@vietmate.vn", "Vietmate@123"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("khóa bởi quản trị viên");
    }

    @Test
    @DisplayName("Kích hoạt lại thành công: cập nhật status = ACTIVE, deactivated_at = null")
    void reactivateAccount_Success_SetsActiveAndClearsDeactivatedAt() {
        sampleUser.setStatus(UserStatus.DEACTIVATED);
        sampleUser.setDeactivatedAt(LocalDateTime.now().minusDays(5));
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User result = service.reactivateAccount("traveler@vietmate.vn");

        assertThat(result.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(result.getDeactivatedAt()).isNull();
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("Từ chối kích hoạt lại khi tài khoản bị khóa bởi Admin (LOCKED)")
    void reactivateAccount_WhenLocked_ThrowsIllegalStateException() {
        sampleUser.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        assertThatThrownBy(() -> service.reactivateAccount("traveler@vietmate.vn"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("khóa bởi quản trị viên");
    }

    @Test
    @DisplayName("isUserVisible trả về true khi user ở trạng thái ACTIVE")
    void isUserVisible_ActiveUser_ReturnsTrue() {
        when(userRepository.findById(10L)).thenReturn(Optional.of(sampleUser));
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(sampleUser));

        assertThat(service.isUserVisible(10L)).isTrue();
        assertThat(service.isUserVisible("traveler@vietmate.vn")).isTrue();
    }

    @Test
    @DisplayName("isUserVisible trả về false khi user ở trạng thái DEACTIVATED hoặc LOCKED")
    void isUserVisible_DeactivatedOrLocked_ReturnsFalse() {
        sampleUser.setStatus(UserStatus.DEACTIVATED);
        when(userRepository.findById(10L)).thenReturn(Optional.of(sampleUser));

        assertThat(service.isUserVisible(10L)).isFalse();

        sampleUser.setStatus(UserStatus.LOCKED);
        assertThat(service.isUserVisible(10L)).isFalse();
    }
}

