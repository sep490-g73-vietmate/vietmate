package com.vietmate.notification.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.common.mail.EmailService;
import com.vietmate.notification.dto.NotificationRealtimeDto;
import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.repository.NotificationRepository;
import com.vietmate.notification.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationRealtimePushTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserSettingsService settingsService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private EmailService emailService;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    private NotificationServiceImpl notificationService;

    private User recipient;
    private UserSettings settings;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationServiceImpl(
                notificationRepository, settingsService, userRepository, emailService,
                messagingTemplate, "http://localhost:8080");

        recipient = new User();
        recipient.setId(50L);
        recipient.setEmail("binh.tran@gmail.com");

        settings = new UserSettings(50L);
        settings.setNotifyInApp(true);
        settings.setNotifyEmail(false);
        settings.setNotifyTrip(true);
        settings.setNotifyMessage(true);
    }

    @Test
    @DisplayName("notify: stores notification and pushes realtime event to /user/{email}/queue/notifications")
    void shouldPushRealtimeNotificationWhenStored() {
        when(settingsService.settingsOf(50L)).thenReturn(settings);
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(999L);
            return n;
        });
        when(notificationRepository.countByUserIdAndReadFalse(50L)).thenReturn(3L);
        when(userRepository.findById(50L)).thenReturn(Optional.of(recipient));

        boolean stored = notificationService.notify(50L, NotificationType.INVITATION,
                "Lời mời tham gia chuyến đi", "Bạn nhận được lời mời tham gia chuyến đi Hà Giang.", "/trips/1");

        assertThat(stored).isTrue();

        ArgumentCaptor<NotificationRealtimeDto> payloadCaptor = ArgumentCaptor.forClass(NotificationRealtimeDto.class);
        verify(messagingTemplate).convertAndSendToUser(
                eq("binh.tran@gmail.com"),
                eq("/queue/notifications"),
                payloadCaptor.capture());

        NotificationRealtimeDto payload = payloadCaptor.getValue();
        assertThat(payload).isNotNull();
        assertThat(payload.getId()).isEqualTo(999L);
        assertThat(payload.getType()).isEqualTo("INVITATION");
        assertThat(payload.getTitle()).isEqualTo("Lời mời tham gia chuyến đi");
        assertThat(payload.getContent()).isEqualTo("Bạn nhận được lời mời tham gia chuyến đi Hà Giang.");
        assertThat(payload.getLink()).isEqualTo("/trips/1");
        assertThat(payload.getUnreadCount()).isEqualTo(3L);
    }

    @Test
    @DisplayName("notify: does not push realtime event when in-app notification is disabled and not always in-app")
    void shouldNotPushWhenNotificationNotWanted() {
        settings.setNotifyInApp(false);
        settings.setNotifyTrip(false);
        when(settingsService.settingsOf(50L)).thenReturn(settings);

        boolean stored = notificationService.notify(50L, NotificationType.POLL,
                "Khảo sát mới", "Có một khảo sát mới trong nhóm.", "/trips/1/polls");

        assertThat(stored).isFalse();
        verifyNoInteractions(messagingTemplate);
    }
}
