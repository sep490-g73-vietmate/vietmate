package com.vietmate.common.security;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.member.service.TripPermissionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interceptor enforcing authentication and ACTIVE trip membership on STOMP frames (GBR-07, DR-28).
 * CONNECT: user must be authenticated.
 * SUBSCRIBE / SEND:
 *   - User must be authenticated.
 *   - For /topic/trips/{tripId}/chat and /app/trips/{tripId}/chat: user must be an ACTIVE member of the trip.
 *   - Direct SEND to /topic is blocked to prevent bypassing persistence and business validation.
 */
@Component
public class WebSocketChannelInterceptor implements ChannelInterceptor {

    private static final Logger log = LoggerFactory.getLogger(WebSocketChannelInterceptor.class);

    private static final Pattern TRIP_CHAT_DESTINATION_PATTERN =
            Pattern.compile("^/(?:topic|app)/trips/(\\d+)/chat/?$");

    private final UserRepository userRepository;
    private final TripPermissionService tripPermissionService;

    public WebSocketChannelInterceptor(UserRepository userRepository,
                                       TripPermissionService tripPermissionService) {
        this.userRepository = userRepository;
        this.tripPermissionService = tripPermissionService;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message;
        }

        if (command == StompCommand.CONNECT) {
            Principal principal = accessor.getUser();
            if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
                throw new AccessDeniedException("User must be authenticated to connect to WebSocket");
            }
            requireActiveAccount(principal.getName());
        } else if (command == StompCommand.SUBSCRIBE || command == StompCommand.SEND) {
            Principal principal = accessor.getUser();
            if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
                throw new AccessDeniedException("User must be authenticated for " + command);
            }
            requireActiveAccount(principal.getName());

            String destination = accessor.getDestination();
            if (destination != null) {
                validateDestinationAccess(command, destination, principal.getName());
            }
        }

        return message;
    }

    /** DEF-61: an open chat page of an account locked or deactivated meanwhile can no longer connect, subscribe or send. */
    private void requireActiveAccount(String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new AccessDeniedException("User not found: " + userEmail));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("Account " + userEmail + " is not active");
        }
    }

    private void validateDestinationAccess(StompCommand command, String destination, String userEmail) {
        // Prevent direct SEND to /topic (clients must send to /app so messages are validated and saved)
        if (command == StompCommand.SEND && destination.startsWith("/topic/")) {
            throw new AccessDeniedException("Direct send to /topic is not permitted. Send to /app instead.");
        }

        // Validate trip chat destinations
        if (destination.startsWith("/topic/trips/") || destination.startsWith("/app/trips/")) {
            Matcher matcher = TRIP_CHAT_DESTINATION_PATTERN.matcher(destination);
            if (!matcher.matches()) {
                throw new AccessDeniedException("Invalid trip destination: " + destination);
            }

            Long tripId;
            try {
                tripId = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException e) {
                throw new AccessDeniedException("Invalid trip id in destination: " + destination);
            }

            User user = userRepository.findByEmail(userEmail)
                    .orElseThrow(() -> new AccessDeniedException("User not found: " + userEmail));

            if (!tripPermissionService.isActiveMember(tripId, user.getId())) {
                throw new AccessDeniedException(
                        "User " + userEmail + " is not an active member of trip " + tripId);
            }
        }
    }
}
