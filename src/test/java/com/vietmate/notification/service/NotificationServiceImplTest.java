package com.vietmate.notification.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserSettings;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.mail.EmailService;
import com.vietmate.notification.entity.Notification;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.repository.NotificationRepository;
import com.vietmate.notification.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Task 2.11: shared notification service; the receiver's settings (UC015) decide the channels. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceImplTest {

    @Mock NotificationRepository repository;
    @Mock UserSettingsService settingsService;
    @Mock UserRepository userRepository;
    @Mock EmailService emailService;

    private NotificationServiceImpl service;
    private UserSettings settings;

    @BeforeEach
    void setUp() {
        service = new NotificationServiceImpl(repository, settingsService, userRepository, emailService, "http://vm.test");
        settings = new UserSettings(7L);
        when(settingsService.settingsOf(anyLong())).thenReturn(settings);
        User u = new User("an@gmail.com", "an", "An", "x");
        u.setId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(u));
    }

    @Test
    void storesInAppAndSendsEmailWithTheLink() {
        assertThat(service.notify(7L, NotificationType.JOIN_REQUEST, "Yêu cầu mới", "  Em muốn tham gia  ", "/trips/3/join-requests")).isTrue();

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getContent()).isEqualTo("Em muốn tham gia");
        assertThat(saved.getValue().isRead()).isFalse();
        verify(emailService).send(eq("an@gmail.com"), eq("VietMate - Yêu cầu mới"), contains("http://vm.test/trips/3/join-requests"));
    }

    @Test
    void aSwitchedOffTypeIsNotDelivered() {
        settings.setNotifyJoinRequest(false);

        assertThat(service.notify(7L, NotificationType.JOIN_REQUEST, "t", "c", null)).isFalse();
        verify(repository, never()).save(any());
        verifyNoInteractions(emailService);
    }

    @Test
    void emailOnlyWhenTheEmailChannelIsOnAndNeverForChat() {
        settings.setNotifyEmail(false);
        service.notify(7L, NotificationType.SETTLEMENT, "t", "c", null);
        settings.setNotifyEmail(true);
        service.notify(7L, NotificationType.MESSAGE, "t", "c", null);

        verifyNoInteractions(emailService);
        verify(repository, times(2)).save(any());
    }

    @Test
    void accountNoticesStayInTheAppEvenWhenInAppIsOff() {
        settings.setNotifyInApp(false);
        settings.setNotifyEmail(false);

        assertThat(service.notify(7L, NotificationType.EXPENSE, "t", "c", null)).isFalse();
        assertThat(service.notify(7L, NotificationType.VERIFICATION, "t", "c", null)).isTrue();
        verify(repository, times(1)).save(any());
    }

    @Test
    void notifyAllSkipsDuplicatesAndCountsStored() {
        assertThat(service.notifyAll(List.of(7L, 7L, 8L), NotificationType.REPORT, "t", "c", null)).isEqualTo(2);
    }

    @Test
    void contentIsRequired() {
        assertThatThrownBy(() -> service.notify(7L, NotificationType.SYSTEM, "t", " ", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void usersCanOnlyReadTheirOwnNotifications() {
        Notification mine = new Notification(7L, NotificationType.SYSTEM, null, "c", null);
        when(repository.findByIdAndUserId(1L, 7L)).thenReturn(Optional.of(mine));
        when(repository.findByIdAndUserId(1L, 8L)).thenReturn(Optional.empty());

        service.markRead(7L, 1L);
        assertThat(mine.isRead()).isTrue();
        assertThatThrownBy(() -> service.markRead(8L, 1L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void countUnreadForTheBell() {
        when(repository.countByUserIdAndReadFalse(7L)).thenReturn(4L);
        assertThat(service.countUnread(7L)).isEqualTo(4);
        assertThat(service.countUnread(null)).isZero();
    }
}
