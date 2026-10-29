package com.vietmate.account.service.impl;

import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.AccountLifecycleService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
public class AccountLifecycleServiceImpl implements AccountLifecycleService {

    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public AccountLifecycleServiceImpl(UserRepository userRepository,
                                       JdbcTemplate jdbcTemplate,
                                       PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OwnedTripDto> getUnfinishedOwnedTrips(String email) {
        if (email == null || email.trim().isEmpty()) {
            return Collections.emptyList();
        }

        Optional<User> userOpt = userRepository.findByEmail(email.trim().toLowerCase());
        if (userOpt.isEmpty()) {
            return Collections.emptyList();
        }

        User user = userOpt.get();
        String sql = """
            SELECT t.id, t.title, t.status, t.destination
            FROM trips t
            JOIN trip_members tm ON t.id = tm.trip_id
            WHERE tm.user_id = ?
              AND tm.role = 'OWNER'
              AND tm.status = 'ACTIVE'
              AND t.status <> 'COMPLETED'
            ORDER BY t.start_date ASC
            """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> new OwnedTripDto(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("status"),
                rs.getString("destination")
        ), user.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean canDeactivate(String email) {
        return getUnfinishedOwnedTrips(email).isEmpty();
    }

    @Override
    @Transactional
    public User deactivateAccount(String email, String password) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email không hợp lệ.");
        }

        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng."));

        if (user.getStatus() == UserStatus.LOCKED) {
            throw new IllegalStateException("Tài khoản đang bị khóa bởi quản trị viên.");
        }

        if (user.getStatus() == UserStatus.DEACTIVATED) {
            throw new IllegalStateException("Tài khoản đã ở trạng thái vô hiệu hóa.");
        }

        // Kiểm tra điều kiện bị chặn: chủ chuyến của chuyến chưa COMPLETED (GBR-11)
        List<OwnedTripDto> unfinishedTrips = getUnfinishedOwnedTrips(email);
        if (!unfinishedTrips.isEmpty()) {
            throw new IllegalStateException("Bạn không thể vô hiệu hóa tài khoản vì đang là chủ chuyến của chuyến đi chưa hoàn thành.");
        }

        // Xác thực mật khẩu
        if (password == null || password.trim().isEmpty() || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu không chính xác.");
        }

        // Vô hiệu hóa tài khoản (DR-54: không bao giờ xóa dữ liệu)
        user.setStatus(UserStatus.DEACTIVATED);
        user.setDeactivatedAt(LocalDateTime.now());
        return userRepository.save(user);
    }

    @Override
    @Transactional
    public User reactivateAccount(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email không hợp lệ.");
        }

        User user = userRepository.findByEmail(email.trim().toLowerCase())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy người dùng."));

        if (user.getStatus() == UserStatus.LOCKED) {
            throw new IllegalStateException("Tài khoản đã bị khóa bởi quản trị viên và không thể kích hoạt lại.");
        }

        user.setStatus(UserStatus.ACTIVE);
        user.setDeactivatedAt(null);
        return userRepository.save(user);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isUserVisible(Long userId) {
        if (userId == null) {
            return false;
        }
        return userRepository.findById(userId)
                .map(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isUserVisible(String email) {
        if (email == null || email.trim().isEmpty()) {
            return false;
        }
        return userRepository.findByEmail(email.trim().toLowerCase())
                .map(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElse(false);
    }
}

