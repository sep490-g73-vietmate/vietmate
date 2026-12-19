package com.vietmate.account.service;

import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.entity.User;

import java.util.List;

public interface AccountLifecycleService {

    /**
     * Lấy danh sách các chuyến đi mà người dùng đang làm chủ (OWNER, ACTIVE) nhưng chưa hoàn thành (status != COMPLETED).
     */
    List<OwnedTripDto> getUnfinishedOwnedTrips(String email);

    /**
     * Kiểm tra xem người dùng có thể vô hiệu hóa tài khoản hay không.
     * Trả về true nếu không làm chủ chuyến đi chưa hoàn thành nào.
     */
    boolean canDeactivate(String email);

    /**
     * Vô hiệu hóa tài khoản (UC016).
     * Kiểm tra điều kiện bị chặn, xác thực mật khẩu, cập nhật status = DEACTIVATED, deactivated_at = now.
     */
    User deactivateAccount(String email, String password);

    /**
     * Kích hoạt lại tài khoản (UC003).
     * Cập nhật status = ACTIVE, deactivated_at = null.
     */
    User reactivateAccount(String email);

    /**
     * Kiểm tra xem một người dùng có hiển thị với người khác hay không (ACTIVE: có; DEACTIVATED và LOCKED: không).
     */
    boolean isUserVisible(Long userId);

    boolean isUserVisible(String email);
}

