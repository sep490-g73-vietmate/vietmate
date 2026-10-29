package com.vietmate.account.service.impl;

import com.vietmate.account.dto.PastTripSummaryDto;
import com.vietmate.account.dto.PublicUserProfileDto;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.repository.UserSettingsRepository;
import com.vietmate.account.service.UserProfileService;
import com.vietmate.account.service.UserSettingsService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Date;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Service
public class UserProfileServiceImpl implements UserProfileService {

    private final UserRepository userRepository;
    private final TravelProfileRepository travelProfileRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final UserSettingsService userSettingsService;
    private final JdbcTemplate jdbcTemplate;

    public UserProfileServiceImpl(UserRepository userRepository,
                                  TravelProfileRepository travelProfileRepository,
                                  UserSettingsRepository userSettingsRepository,
                                  UserSettingsService userSettingsService,
                                  JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository;
        this.travelProfileRepository = travelProfileRepository;
        this.userSettingsRepository = userSettingsRepository;
        this.userSettingsService = userSettingsService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(readOnly = true)
    public PublicUserProfileDto getPublicProfile(String targetUsername, String viewerEmail, boolean isViewerAdmin) {
        if (!StringUtils.hasText(targetUsername)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng.");
        }

        User targetUser = userRepository.findByUsername(targetUsername.trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng."));

        // Người cần xem có status DEACTIVATED hoặc LOCKED (trừ khi người xem là ADMIN) -> 404
        if (!isViewerAdmin && targetUser.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Người dùng không tồn tại hoặc đã bị vô hiệu hóa.");
        }

        User viewer = null;
        if (StringUtils.hasText(viewerEmail)) {
            viewer = userRepository.findByEmail(viewerEmail.trim().toLowerCase()).orElse(null);
        }

        // Lấy cài đặt quyền riêng tư của chủ hồ sơ
        UserSettings settings = userSettingsRepository.findByUserId(targetUser.getId())
                .orElseGet(() -> userSettingsService.getOrCreateSettings(targetUser.getId()));

        // Kiểm tra quyền xem đầy đủ
        boolean hasFullAccess = false;
        if (isViewerAdmin) {
            hasFullAccess = true;
        } else if (viewer != null) {
            ProfileVisibility visibility = settings.getProfileVisibility();
            if (visibility == ProfileVisibility.PUBLIC) {
                hasFullAccess = true;
            } else if (visibility == ProfileVisibility.TRIP_MEMBERS) {
                hasFullAccess = doUsersShareActiveTrip(viewer.getId(), targetUser.getId());
            } else if (visibility == ProfileVisibility.PRIVATE) {
                hasFullAccess = false;
            }
        }

        PublicUserProfileDto dto = new PublicUserProfileDto();
        dto.setId(targetUser.getId());
        dto.setUsername(targetUser.getUsername());
        dto.setFullName(targetUser.getFullName());
        dto.setAvatarUrl(targetUser.getAvatarUrl());
        dto.setVerified(targetUser.isVerified());

        // Điểm đánh giá bạn đồng hành trung bình & số lượt đánh giá
        populateCompanionReviewsStats(targetUser.getId(), dto);

        if (!hasFullAccess) {
            dto.setPrivateProfile(true);
            return dto;
        }

        dto.setPrivateProfile(false);

        // Số chuyến đi COMPLETED
        dto.setCompletedTripsCount(countCompletedTrips(targetUser.getId()));

        // Thông tin hồ sơ du lịch
        TravelProfile profile = travelProfileRepository.findByUserId(targetUser.getId()).orElse(null);
        if (profile != null) {
            dto.setBio(profile.getBio());
            dto.setGenderDisplay(formatGender(profile.getGender()));
            dto.setTravelStyleDisplay(formatTravelStyle(profile.getTravelStyle()));
            dto.setBudgetLevelDisplay(formatBudgetLevel(profile.getBudgetLevel()));
            dto.setSpecialNeeds(profile.getSpecialNeeds());
            dto.setInterests(parseInterestsJson(profile.getInterests()));
        }

        // Quyền hiển thị số điện thoại
        dto.setShowPhone(settings.isShowPhoneNumber());
        if (settings.isShowPhoneNumber()) {
            dto.setPhoneNumber(targetUser.getPhoneNumber());
        }

        // Quyền hiển thị ngày sinh
        dto.setShowDob(settings.isShowDateOfBirth());
        if (settings.isShowDateOfBirth() && profile != null) {
            dto.setDateOfBirth(profile.getDateOfBirth());
            dto.setAge(profile.getAge() != null ? profile.getAge().intValue() : null);
        }

        // Quyền hiển thị danh sách chuyến đã đi
        dto.setShowPastTrips(settings.isShowPastTrips());
        if (settings.isShowPastTrips()) {
            dto.setPastTrips(getCompletedTrips(targetUser.getId()));
        }

        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean doUsersShareActiveTrip(Long user1Id, Long user2Id) {
        if (user1Id == null || user2Id == null) {
            return false;
        }
        if (user1Id.equals(user2Id)) {
            return true;
        }
        String sql = """
            SELECT COUNT(*)
            FROM trip_members tm1
            JOIN trip_members tm2 ON tm1.trip_id = tm2.trip_id
            WHERE tm1.user_id = ? AND tm1.status = 'ACTIVE'
              AND tm2.user_id = ? AND tm2.status = 'ACTIVE'
            """;
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, user1Id, user2Id);
        return count != null && count > 0;
    }

    private void populateCompanionReviewsStats(Long userId, PublicUserProfileDto dto) {
        String sql = """
            SELECT AVG(rating) as avg_rating, COUNT(*) as review_count
            FROM companion_reviews
            WHERE reviewee_id = ?
            """;
        try {
            Map<String, Object> map = jdbcTemplate.queryForMap(sql, userId);
            Number avgNum = (Number) map.get("avg_rating");
            Number countNum = (Number) map.get("review_count");

            int count = countNum != null ? countNum.intValue() : 0;
            double avg = avgNum != null ? avgNum.doubleValue() : 0.0;
            double roundedAvg = Math.round(avg * 10.0) / 10.0;

            dto.setAverageRating(roundedAvg);
            dto.setReviewCount(count);
        } catch (Exception e) {
            dto.setAverageRating(0.0);
            dto.setReviewCount(0);
        }
    }

    private int countCompletedTrips(Long userId) {
        String sql = """
            SELECT COUNT(DISTINCT t.id)
            FROM trips t
            JOIN trip_members tm ON t.id = tm.trip_id
            WHERE tm.user_id = ? AND tm.status = 'ACTIVE' AND t.status = 'COMPLETED'
            """;
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, userId);
        return count != null ? count : 0;
    }

    private List<PastTripSummaryDto> getCompletedTrips(Long userId) {
        String sql = """
            SELECT t.id, t.title, t.destination, t.start_date, t.end_date
            FROM trips t
            JOIN trip_members tm ON t.id = tm.trip_id
            WHERE tm.user_id = ? AND tm.status = 'ACTIVE' AND t.status = 'COMPLETED'
            ORDER BY t.end_date DESC
            """;
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            Date start = rs.getDate("start_date");
            Date end = rs.getDate("end_date");
            return new PastTripSummaryDto(
                    rs.getLong("id"),
                    rs.getString("title"),
                    rs.getString("destination"),
                    start != null ? start.toLocalDate() : null,
                    end != null ? end.toLocalDate() : null
            );
        }, userId);
    }

    private String formatGender(Gender gender) {
        if (gender == null) return "Chưa thiết lập";
        return switch (gender) {
            case MALE -> "Nam";
            case FEMALE -> "Nữ";
            case OTHER -> "Khác";
        };
    }

    private String formatTravelStyle(TravelStyle style) {
        if (style == null) return "Chưa thiết lập";
        return switch (style) {
            case RELAXED -> "Nghỉ dưỡng 🌴";
            case BALANCED -> "Cân bằng 🧭";
            case ADVENTUROUS -> "Khám phá / Phượt 🧗‍♂️";
        };
    }

    private String formatBudgetLevel(BudgetLevel level) {
        if (level == null) return "Chưa thiết lập";
        return switch (level) {
            case LOW -> "Tiết kiệm (Budget)";
            case MEDIUM -> "Trung bình (Mid-range)";
            case HIGH -> "Cao cấp (Luxury)";
        };
    }

    private List<String> parseInterestsJson(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        String clean = json.trim();
        if (clean.startsWith("[") && clean.endsWith("]")) {
            clean = clean.substring(1, clean.length() - 1).trim();
        }
        if (clean.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        String[] tokens = clean.split(",");
        for (String token : tokens) {
            token = token.trim();
            if (token.startsWith("\"") && token.endsWith("\"") && token.length() >= 2) {
                token = token.substring(1, token.length() - 1);
            }
            token = token.replace("\\\"", "\"").replace("\\\\", "\\").trim();
            if (StringUtils.hasText(token)) {
                result.add(token);
            }
        }
        return result;
    }
}
