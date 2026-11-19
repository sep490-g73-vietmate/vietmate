package com.vietmate.community.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.community.dto.ChatMemberViewDto;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.ChatRoomViewDto;
import com.vietmate.community.dto.SendMessageRequest;
import com.vietmate.community.entity.Message;
import com.vietmate.community.entity.MessageStatus;
import com.vietmate.community.repository.MessageRepository;
import com.vietmate.community.service.ChatService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ChatServiceImpl implements ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final TripPermissionService tripPermissionService;
    private final FileStorageService fileStorageService;
    private final TripRepository tripRepository;
    private final EntityManager entityManager;
    private final MessageSource messageSource;
    private final ObjectMapper objectMapper;

    public ChatServiceImpl(MessageRepository messageRepository,
            UserRepository userRepository,
            TripPermissionService tripPermissionService,
            FileStorageService fileStorageService) {
        this(messageRepository, userRepository, tripPermissionService, fileStorageService, null, null, null);
    }

    @Autowired
    public ChatServiceImpl(MessageRepository messageRepository,
            UserRepository userRepository,
            TripPermissionService tripPermissionService,
            FileStorageService fileStorageService,
            TripRepository tripRepository,
            EntityManager entityManager,
            MessageSource messageSource) {
        this.messageRepository = messageRepository;
        this.userRepository = userRepository;
        this.tripPermissionService = tripPermissionService;
        this.fileStorageService = fileStorageService;
        this.tripRepository = tripRepository;
        this.entityManager = entityManager;
        this.messageSource = messageSource != null ? messageSource : buildDefaultMessageSource();
        this.objectMapper = new ObjectMapper();
    }

    private static MessageSource buildDefaultMessageSource() {
        ResourceBundleMessageSource ms = new ResourceBundleMessageSource();
        ms.setBasename("messages/community");
        ms.setDefaultEncoding(StandardCharsets.UTF_8.name());
        ms.setUseCodeAsDefaultMessage(true);
        return ms;
    }

    private String msg(String key, Object... args) {
        return messageSource.getMessage(key, args, LocaleContextHolder.getLocale());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatMessageDto> getMessageHistory(Long tripId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);

        // Enforce GBR-07, DR-28: Active trip members only
        tripPermissionService.requireMember(tripId, currentUser.getId());

        // Load messages chronologically (GBR-09)
        List<Message> messages = messageRepository.findByTripIdAndStatusOrderByCreatedAtAsc(tripId,
                MessageStatus.VISIBLE);
        if (messages.isEmpty()) {
            return Collections.emptyList();
        }

        // Cache senders to avoid N+1 queries
        Set<Long> senderIds = messages.stream().map(Message::getSenderId).collect(Collectors.toSet());
        Map<Long, User> userMap = userRepository.findAllById(senderIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        String fallbackSender = msg("chat.member.fallback");
        return messages.stream().map(m -> {
            User sender = userMap.get(m.getSenderId());
            String senderName = sender != null ? sender.getFullName() : fallbackSender;
            String senderAvatar = sender != null ? sender.getAvatarUrl() : null;
            List<String> imageUrls = parseImagePaths(m.getImagePaths());
            boolean isMe = m.getSenderId().equals(currentUser.getId());

            ChatMessageDto dto = new ChatMessageDto(
                    m.getId(),
                    m.getTripId(),
                    m.getSenderId(),
                    senderName,
                    senderAvatar,
                    m.getContent(),
                    imageUrls,
                    m.getCreatedAt(),
                    isMe);
            if (sender != null) {
                dto.setSenderEmail(sender.getEmail());
            }
            return dto;
        }).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ChatRoomViewDto getChatRoomView(Long tripId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        tripPermissionService.requireMember(tripId, currentUser.getId());

        String ownerRoleLabel = msg("chat.role.owner");
        String memberRoleLabel = msg("chat.role.member");

        ChatRoomViewDto view = new ChatRoomViewDto();
        view.setTripId(tripId);
        view.setCurrentUserName(currentUser.getFullName());
        view.setCurrentUserEmail(currentUser.getEmail());
        view.setCurrentUserInitials(ChatMessageDto.computeInitials(currentUser.getFullName()));
        view.setCurrentUserRoleLabel(memberRoleLabel);

        Trip trip = tripRepository != null ? tripRepository.findById(tripId).orElse(null) : null;
        if (trip != null) {
            view.setTripTitle(trip.getTitle());
            view.setDestination(trip.getDestination());
            view.setPartySize(trip.getPartySize() != null ? trip.getPartySize() : 1);
            view.setStatusCode(trip.getStatus() != null ? trip.getStatus().name() : "UPCOMING");
            view.setStatusLabel(formatTripStatus(trip.getStatus()));
            if (trip.getStartDate() != null && trip.getEndDate() != null) {
                long days = Math.max(1, ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1);
                long nights = Math.max(0, days - 1);
                String duration = nights > 0
                        ? msg("chat.trip.duration.days.nights", days, nights)
                        : msg("chat.trip.duration.days", days);
                view.setDateRangeLabel(trip.getStartDate().format(SHORT_DATE) + " - "
                        + trip.getEndDate().format(FULL_DATE) + duration);
            }
            if (Objects.equals(trip.getOwnerId(), currentUser.getId())) {
                view.setCurrentUserRoleLabel(ownerRoleLabel);
            }
        } else {
            view.setTripTitle(msg("chat.trip.fallback.title", tripId));
            view.setDestination(msg("chat.trip.fallback.destination"));
            view.setStatusCode("UPCOMING");
            view.setStatusLabel(msg("chat.trip.status.active"));
            view.setPartySize(1);
        }

        if (entityManager != null) {
            List<TripMember> activeMembers = entityManager.createQuery(
                    "SELECT m FROM TripMember m WHERE m.tripId = :tripId AND m.status = :status ORDER BY m.joinedAt ASC",
                    TripMember.class)
                    .setParameter("tripId", tripId)
                    .setParameter("status", MemberStatus.ACTIVE)
                    .getResultList();

            Set<Long> memberUserIds = activeMembers.stream().map(TripMember::getUserId).collect(Collectors.toSet());
            Map<Long, User> memberUserMap = memberUserIds.isEmpty()
                    ? Collections.emptyMap()
                    : userRepository.findAllById(memberUserIds).stream()
                            .collect(Collectors.toMap(User::getId, Function.identity()));

            List<ChatMemberViewDto> memberDtos = activeMembers.stream()
                    .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER))
                    .map(m -> {
                        User u = memberUserMap.get(m.getUserId());
                        String fullName = u != null ? u.getFullName() : msg("chat.member.fallback.id", m.getUserId());
                        String username = u != null ? u.getUsername() : "";
                        String avatarUrl = u != null ? u.getAvatarUrl() : null;
                        boolean verified = u != null && u.isVerified();
                        boolean isOwner = m.getRole() == TripRole.OWNER;
                        boolean isMe = Objects.equals(m.getUserId(), currentUser.getId());
                        if (isMe && isOwner) {
                            view.setCurrentUserRoleLabel(ownerRoleLabel);
                        }
                        return new ChatMemberViewDto(
                                m.getUserId(),
                                fullName,
                                username,
                                avatarUrl,
                                ChatMessageDto.computeInitials(fullName),
                                isOwner,
                                isMe,
                                verified,
                                isOwner ? ownerRoleLabel : memberRoleLabel);
                    })
                    .toList();

            view.setMembers(memberDtos);
            view.setActiveMemberCount(memberDtos.size());
            if (view.getPartySize() < memberDtos.size()) {
                view.setPartySize(memberDtos.size());
            }
        }

        return view;
    }

    private String formatTripStatus(TripStatus status) {
        if (status == null) {
            return msg("chat.trip.status.active");
        }
        return switch (status) {
            case DRAFT -> msg("chat.trip.status.draft");
            case UPCOMING -> msg("chat.trip.status.upcoming");
            case ONGOING -> msg("chat.trip.status.ongoing");
            case COMPLETED -> msg("chat.trip.status.completed");
        };
    }

    @Override
    @Transactional
    public ChatMessageDto sendMessage(Long tripId, String currentUserEmail, SendMessageRequest request,
            List<MultipartFile> photos) {
        User currentUser = getCurrentUser(currentUserEmail);

        // Enforce GBR-07, DR-28: Active trip members only
        tripPermissionService.requireMember(tripId, currentUser.getId());

        String content = request != null && StringUtils.hasText(request.getContent()) ? request.getContent().trim()
                : null;
        List<MultipartFile> validPhotos = photos != null
                ? photos.stream().filter(p -> p != null && !p.isEmpty()).toList()
                : Collections.emptyList();

        // Enforce body constraint: content OR images must be present
        if (content == null && validPhotos.isEmpty()) {
            throw new BusinessException(msg("message.empty"));
        }

        // Enforce GBR-08: Content <= 1000 characters
        if (content != null && content.length() > 1000) {
            throw new BusinessException(msg("validation.message.content.max"));
        }

        // Enforce GBR-08, DR-29: Maximum 5 images
        if (validPhotos.size() > 5) {
            throw new BusinessException(msg("message.photos.max"));
        }

        List<String> storedPaths = new ArrayList<>();
        String folder = "trips/" + tripId + "/chat";
        for (MultipartFile photo : validPhotos) {
            StoredFile stored = fileStorageService.store(photo, folder, FileRules.IMAGE_5MB);
            storedPaths.add(stored.path());
        }

        String imagePathsJson = null;
        if (!storedPaths.isEmpty()) {
            try {
                imagePathsJson = objectMapper.writeValueAsString(storedPaths);
            } catch (JsonProcessingException e) {
                log.error("Failed to serialize chat image paths", e);
                throw new BusinessException(msg("message.photos.serialize.error"));
            }
        }

        Message message = new Message(tripId, currentUser.getId(), content, imagePathsJson);
        Message saved = messageRepository.save(message);

        ChatMessageDto dto = new ChatMessageDto(
                saved.getId(),
                saved.getTripId(),
                currentUser.getId(),
                currentUser.getFullName(),
                currentUser.getAvatarUrl(),
                saved.getContent(),
                storedPaths,
                saved.getCreatedAt(),
                true);
        dto.setSenderEmail(currentUser.getEmail());
        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadChatAttachment(Long tripId, String filename, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);

        // Enforce GBR-07, DR-28: Only ACTIVE members of this trip may view chat
        // attachments
        tripPermissionService.requireMember(tripId, currentUser.getId());

        if (!StringUtils.hasText(filename)
                || filename.contains("/")
                || filename.contains("\\")
                || filename.contains("..")) {
            throw new FileStorageException(msg("message.attachment.invalid.path"));
        }

        String relativePath = "trips/" + tripId + "/chat/" + filename.trim();
        return fileStorageService.load(relativePath);
    }

    private User getCurrentUser(String email) {
        if (!StringUtils.hasText(email)) {
            throw new AccessDeniedException(msg("message.auth.required"));
        }
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException(msg("message.user.not.found", email)));
    }

    private List<String> parseImagePaths(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse image paths JSON");
            return Collections.emptyList();
        }
    }
}
