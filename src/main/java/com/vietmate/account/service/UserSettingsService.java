package com.vietmate.account.service;

import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.entity.NotificationCategory;
import com.vietmate.account.entity.NotificationChannel;
import com.vietmate.account.entity.UserSettings;

public interface UserSettingsService {

    /**
     * Lấy cài đặt quyền riêng tư cho người dùng (tự tạo bản ghi mặc định nếu chưa tồn tại).
     */
    PrivacySettingsForm getPrivacySettings(String email);

    /**
     * Cập nhật cài đặt quyền riêng tư của chính người dùng.
     */
    void updatePrivacySettings(String email, PrivacySettingsForm form);

    /**
     * Lấy cài đặt thông báo cho người dùng (tự tạo bản ghi mặc định nếu chưa tồn tại).
     */
    NotificationSettingsForm getNotificationSettings(String email);

    /**
     * Cập nhật cài đặt thông báo của chính người dùng.
     */
    void updateNotificationSettings(String email, NotificationSettingsForm form);

    /**
     * Lấy hoặc tạo bản ghi UserSettings mặc định theo email.
     */
    UserSettings getOrCreateSettings(String email);

    /**
     * Lấy hoặc tạo bản ghi UserSettings mặc định theo userId.
     */
    UserSettings getOrCreateSettings(Long userId);

    /**
     * Kiểm tra người dùng có cho phép gửi thông báo qua kênh (channel) và danh mục (category) hay không.
     * Dùng cho module notification và các module khác gọi.
     *
     * @param userId   ID người dùng nhận thông báo
     * @param category Loại thông báo (TRIP, INVITATION, JOIN_REQUEST, REVIEW, MESSAGE, EXPENSE)
     * @param channel  Kênh gửi (IN_APP, EMAIL)
     * @return true nếu cả kênh và loại thông báo đều được bật; false nếu một trong hai bị tắt hoặc không tìm thấy user
     */
    boolean allows(Long userId, NotificationCategory category, NotificationChannel channel);

    /**
     * Phương thức tiện ích cho phép truyền tên chuỗi (không phân biệt hoa thường).
     */
    boolean allows(Long userId, String category, String channel);

    /**
     * Kiểm tra theo email của người dùng.
     */
    boolean allows(String email, NotificationCategory category, NotificationChannel channel);
}

