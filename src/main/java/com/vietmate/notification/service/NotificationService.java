package com.vietmate.notification.service;

import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.entity.NotificationType;
import org.springframework.data.domain.Page;

import java.util.Collection;

/**
 * Notifications shared by every module (task 2.11). Other modules only call {@link #notify} / {@link #notifyAll};
 * the notification page (Ánh) uses the read methods.
 * The receiver's settings decide the channels (UC015): nothing is stored when in-app notifications or the
 * type's switch are off, and an email is sent too when email notifications are on.
 */
public interface NotificationService {

    /**
     * Creates a notification for one user. Never throws because of the email: a failed email is only logged.
     *
     * @param link page opened from the notification, e.g. "/trips/3/join-requests"; may be null
     * @return true when the notification was stored in the app
     */
    boolean notify(Long userId, NotificationType type, String title, String content, String link);

    /** Same notification for several users (e.g. every member of a trip); returns how many were stored. */
    int notifyAll(Collection<Long> userIds, NotificationType type, String title, String content, String link);

    /** Number shown on the bell in the header. */
    long countUnread(Long userId);

    /** Newest first, 20 per page. */
    Page<Notification> list(Long userId, int page);

    /** UNREAD -> READ when opened (UC018); another user's notification is treated as not found (DR-27). */
    void markRead(Long userId, Long notificationId);

    int markAllRead(Long userId);
}
