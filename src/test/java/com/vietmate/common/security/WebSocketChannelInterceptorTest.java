package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WebSocketChannelInterceptorTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TripPermissionService tripPermissionService;

    @Mock
    private MessageChannel messageChannel;

    private WebSocketChannelInterceptor interceptor;

    private User activeUser;

    @BeforeEach
    void setUp() {
        interceptor = new WebSocketChannelInterceptor(userRepository, tripPermissionService);
        activeUser = new User();
        activeUser.setId(100L);
        activeUser.setEmail("an.nguyen@gmail.com");
        lenient().when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(activeUser));
    }

    @Test
    @DisplayName("SEND: an account locked while its chat page is open cannot send any more (DEF-61)")
    void shouldBlockSendFromLockedAccount() {
        activeUser.setStatus(com.vietmate.account.entity.UserStatus.LOCKED);
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SEND, "/app/trips/1/chat", principal);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("is not active");
        verify(tripPermissionService, never()).isActiveMember(any(), any());
    }

    @Test
    @DisplayName("CONNECT: a deactivated account cannot open a new connection (DEF-61)")
    void shouldBlockConnectFromDeactivatedAccount() {
        activeUser.setStatus(com.vietmate.account.entity.UserStatus.DEACTIVATED);
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.CONNECT, null, principal);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class);
    }

    private Message<?> createStompMessage(StompCommand command, String destination, Principal principal) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        if (destination != null) {
            accessor.setDestination(destination);
        }
        if (principal != null) {
            accessor.setUser(principal);
        }
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    @DisplayName("CONNECT: authenticated user is allowed to connect")
    void shouldAllowAuthenticatedUserOnConnect() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.CONNECT, null, principal);

        Message<?> result = interceptor.preSend(message, messageChannel);

        assertThat(result).isNotNull();
    }

    @Test
    @DisplayName("CONNECT: unauthenticated user is blocked with AccessDeniedException")
    void shouldBlockUnauthenticatedUserOnConnect() {
        Message<?> message = createStompMessage(StompCommand.CONNECT, null, null);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("User must be authenticated to connect to WebSocket");
    }

    @Test
    @DisplayName("SUBSCRIBE: ACTIVE member is allowed to subscribe to trip chat")
    void shouldAllowActiveMemberToSubscribeTripChat() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SUBSCRIBE, "/topic/trips/1/chat", principal);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(activeUser));
        when(tripPermissionService.isActiveMember(1L, 100L)).thenReturn(true);

        Message<?> result = interceptor.preSend(message, messageChannel);

        assertThat(result).isNotNull();
        verify(tripPermissionService).isActiveMember(1L, 100L);
    }

    @Test
    @DisplayName("SUBSCRIBE: non-ACTIVE member is blocked from subscribing to trip chat (GBR-07, DR-28)")
    void shouldBlockNonActiveMemberFromSubscribingTripChat() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SUBSCRIBE, "/topic/trips/1/chat", principal);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(activeUser));
        when(tripPermissionService.isActiveMember(1L, 100L)).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("is not an active member of trip 1");
    }

    @Test
    @DisplayName("SUBSCRIBE: unauthenticated user is blocked from subscribing")
    void shouldBlockUnauthenticatedUserFromSubscribing() {
        Message<?> message = createStompMessage(StompCommand.SUBSCRIBE, "/topic/trips/1/chat", null);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("User must be authenticated for SUBSCRIBE");
    }

    @Test
    @DisplayName("SUBSCRIBE: invalid trip destination format is blocked")
    void shouldBlockInvalidTripDestinationOnSubscribe() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SUBSCRIBE, "/topic/trips/abc/chat", principal);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Invalid trip destination");
    }

    @Test
    @DisplayName("SUBSCRIBE: authenticated user can subscribe to their notification queue")
    void shouldAllowAuthenticatedUserToSubscribeToNotificationQueue() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SUBSCRIBE, "/user/queue/notifications", principal);

        Message<?> result = interceptor.preSend(message, messageChannel);

        assertThat(result).isNotNull();
    }

    @Test
    @DisplayName("SEND: ACTIVE member is allowed to send message to /app/trips/{tripId}/chat")
    void shouldAllowActiveMemberToSendToTripChat() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SEND, "/app/trips/1/chat", principal);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(activeUser));
        when(tripPermissionService.isActiveMember(1L, 100L)).thenReturn(true);

        Message<?> result = interceptor.preSend(message, messageChannel);

        assertThat(result).isNotNull();
        verify(tripPermissionService).isActiveMember(1L, 100L);
    }

    @Test
    @DisplayName("SEND: non-ACTIVE member is blocked from sending to /app/trips/{tripId}/chat")
    void shouldBlockNonActiveMemberFromSendingToTripChat() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SEND, "/app/trips/1/chat", principal);

        when(userRepository.findByEmail("an.nguyen@gmail.com")).thenReturn(Optional.of(activeUser));
        when(tripPermissionService.isActiveMember(1L, 100L)).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("is not an active member of trip 1");
    }

    @Test
    @DisplayName("SEND: direct SEND to /topic is blocked to prevent bypassing persistence")
    void shouldBlockDirectSendToTopic() {
        Principal principal = () -> "an.nguyen@gmail.com";
        Message<?> message = createStompMessage(StompCommand.SEND, "/topic/trips/1/chat", principal);

        assertThatThrownBy(() -> interceptor.preSend(message, messageChannel))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Direct send to /topic is not permitted");
    }
}
