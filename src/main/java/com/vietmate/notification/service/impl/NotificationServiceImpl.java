package com.vietmate.notification.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.mail.EmailService;
import com.vietmate.notification.dto.NotificationRealtimeDto;
import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.repository.NotificationRepository;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;

/**
 * TODO(Long): the receiver's email is read with UserRepository until the account module offers a lookup service.
 */
@Service
public class NotificationServiceImpl implements NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceImpl.class);
    static final int PAGE_SIZE = 20;

    private final NotificationRepository repository;
    private final UserSettingsService settingsService;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final SimpMessagingTemplate messagingTemplate;
    private final String baseUrl;

    @Autowired
    public NotificationServiceImpl(NotificationRepository repository, UserSettingsService settingsService,
                                   UserRepository userRepository, EmailService emailService,
                                   @Autowired(required = false) SimpMessagingTemplate messagingTemplate,
                                   @Value("${vietmate.base-url:http://localhost:8080}") String baseUrl) {
        this.repository = repository;
        this.settingsService = settingsService;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.messagingTemplate = messagingTemplate;
        this.baseUrl = baseUrl;
    }

    public NotificationServiceImpl(NotificationRepository repository, UserSettingsService settingsService,
                                   UserRepository userRepository, EmailService emailService,
                                   String baseUrl) {
        this(repository, settingsService, userRepository, emailService, null, baseUrl);
    }

    @Override
    @Transactional
    public boolean notify(Long userId, NotificationType type, String title, String content, String link) {
        if (userId == null || type == null || content == null || content.isBlank()) {
            throw new IllegalArgumentException("userId, type and content are required");
        }
        UserSettings settings = settingsService.settingsOf(userId);
        if (!wanted(settings, type)) {
            return false;
        }
        boolean stored = false;
        if (settings.isNotifyInApp() || alwaysInApp(type)) {
            Notification saved = repository.save(new Notification(userId, type, cut(title, 150), cut(content.trim(), 500), cut(link, 255)));
            stored = true;
            pushRealtime(userId, saved);
        }
        if (settings.isNotifyEmail() && type != NotificationType.MESSAGE) {
            sendEmail(userId, title, content, link);
        }
        return stored;
    }

    @Override
    @Transactional
    public int notifyAll(Collection<Long> userIds, NotificationType type, String title, String content, String link) {
        int stored = 0;
        for (Long id : new LinkedHashSet<>(userIds)) {
            if (id != null && notify(id, type, title, content, link)) {
                stored++;
            }
        }
        return stored;
    }

    @Override
    @Transactional(readOnly = true)
    public long countUnread(Long userId) {
        return userId == null ? 0 : repository.countByUserIdAndReadFalse(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Notification> list(Long userId, int page) {
        return repository.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    }

    @Override
    @Transactional
    public void markRead(Long userId, Long notificationId) {
        Notification n = repository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new NotFoundException("Notification " + notificationId));
        if (!n.isRead()) {
            n.setRead(true);
            repository.save(n);
        }
    }

    @Override
    @Transactional
    public int markAllRead(Long userId) {
        return repository.markAllRead(userId);
    }

    /** The switch of UC015 that covers each type; account and system notices cannot be turned off. */
    static boolean wanted(UserSettings s, NotificationType type) {
        return switch (type) {
            case INVITATION -> s.isNotifyInvitation();
            case JOIN_REQUEST -> s.isNotifyJoinRequest();
            case REVIEW -> s.isNotifyReview();
            case OWNER_ELECTION, POLL, TRIP_REMINDER -> s.isNotifyTrip();
            case MESSAGE -> s.isNotifyMessage();
            case EXPENSE, SETTLEMENT -> s.isNotifyExpense();
            case CHECKLIST -> s.isNotifyTrip();
            case VERIFICATION, REPORT, BANNER, AD_STATEMENT, AD_PAYMENT, SYSTEM -> true;
        };
    }

    /** Notices about the account itself stay visible in the app even when in-app notifications are off. */
    private static boolean alwaysInApp(NotificationType type) {
        return switch (type) {
            case VERIFICATION, REPORT, AD_STATEMENT, AD_PAYMENT, SYSTEM -> true;
            default -> false;
        };
    }

    private void sendEmail(Long userId, String title, String content, String link) {
        String email = userRepository.findById(userId).map(User::getEmail).orElse(null);
        if (email == null) {
            return;
        }
        String subject = "VietMate - " + Objects.requireNonNullElse(title, "Thông báo mới");
        String body = content + (link == null ? "" : "\n\nXem chi tiết: " + baseUrl + link)
                + "\n\nBạn có thể tắt email thông báo trong Cài đặt > Thông báo.";
        if (!emailService.send(email, subject, body)) {
            log.debug("Notification email to user {} not sent", userId);
        }
    }

    private void pushRealtime(Long userId, Notification notification) {
        if (messagingTemplate == null || userId == null || notification == null) {
            return;
        }
        try {
            String email = userRepository.findById(userId).map(User::getEmail).orElse(null);
            if (email != null && !email.isBlank()) {
                long unreadCount = countUnread(userId);
                NotificationRealtimeDto dto = new NotificationRealtimeDto(
                        notification.getId(),
                        notification.getType() != null ? notification.getType().name() : null,
                        notification.getTitle(),
                        notification.getContent(),
                        notification.getLink(),
                        unreadCount,
                        notification.getCreatedAt() != null ? notification.getCreatedAt().toString() : null
                );
                messagingTemplate.convertAndSendToUser(email, "/queue/notifications", dto);
            }
        } catch (Exception e) {
            log.warn("Failed to push realtime notification to user {}: {}", userId, e.getMessage());
        }
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
