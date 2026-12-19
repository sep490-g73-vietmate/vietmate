package com.vietmate.admin.service;

import com.vietmate.admin.dto.AdminViews;
import com.vietmate.admin.repository.AdminUserQuery.UserRow;
import org.springframework.data.domain.Page;

/** Admin dashboard (SCR-38) and user accounts (SCR-39). Admin only. */
public interface AdminUserService {

    AdminViews.DashboardStats dashboard();

    /** New users and trips of the last 7, 30 or 90 days, against the period before. */
    AdminViews.Growth growth(int days);

    /** Funnel, popular destinations, activity and report handling time of the last 7, 30 or 90 days. */
    AdminViews.Analytics analytics(int days);

    /** @param keyword part of the email, username or full name; role / status as stored (TRAVELER, LOCKED …) */
    Page<UserRow> search(String keyword, String role, String status, int page);

    AdminViews.UserDetail detail(Long userId);

    /** UC121, GBR-06: locks a traveler account with a reason; the Admin cannot lock themselves or another Admin. */
    void lock(Long adminId, Long userId, String reason);

    void unlock(Long adminId, Long userId);
}
