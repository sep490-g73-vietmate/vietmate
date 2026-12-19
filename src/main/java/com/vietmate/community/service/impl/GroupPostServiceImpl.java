package com.vietmate.community.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.community.dto.AlbumFolderViewDto;
import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.ChatMemberViewDto;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.CommentForm;
import com.vietmate.community.dto.CommentViewDto;
import com.vietmate.community.dto.CreatePostForm;
import com.vietmate.community.dto.EditPostForm;
import com.vietmate.community.dto.FeedPageViewDto;
import com.vietmate.community.dto.PhotoViewDto;
import com.vietmate.community.dto.PostViewDto;
import com.vietmate.community.entity.AlbumFolder;
import com.vietmate.community.entity.Comment;
import com.vietmate.community.entity.Photo;
import com.vietmate.community.entity.Post;
import com.vietmate.community.entity.PostStatus;
import com.vietmate.community.repository.AlbumFolderRepository;
import com.vietmate.community.repository.CommentRepository;
import com.vietmate.community.repository.PhotoRepository;
import com.vietmate.community.repository.PostRepository;
import com.vietmate.community.service.GroupPostService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class GroupPostServiceImpl implements GroupPostService {

    public static final int MAX_PHOTOS_PER_POST = 10;
    /** DEF-76: posts.content limit, the same for a new post and an edited one. */
    public static final int MAX_POST_CONTENT = 5000;
    private static final String POST_TOO_LONG = "Nội dung bài viết tối đa 5.000 ký tự.";
    public static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    public static final int MAX_COMMENT_LENGTH = 1000;

    private static final FileRules POST_IMAGE_RULES = new FileRules(
            Set.of("image/jpeg", "image/png"),
            MAX_PHOTO_BYTES
    );

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private static final byte[] FALLBACK_SAMPLE_JPEG = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46,
            0x49, 0x46, 0x00, 0x01, 0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00,
            (byte) 0xFF, (byte) 0xD9
    };

    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PhotoRepository photoRepository;
    private final UserRepository userRepository;
    private final TripPermissionService tripPermissionService;
    private final FileStorageService fileStorageService;
    private final TripRepository tripRepository;
    private final EntityManager entityManager;
    private final MessageSource messageSource;
    private final AlbumFolderRepository albumFolderRepository;

    public GroupPostServiceImpl(PostRepository postRepository,
                                CommentRepository commentRepository,
                                PhotoRepository photoRepository,
                                UserRepository userRepository,
                                TripPermissionService tripPermissionService,
                                FileStorageService fileStorageService) {
        this(postRepository, commentRepository, photoRepository, userRepository,
                tripPermissionService, fileStorageService, null, null, null, null);
    }

    public GroupPostServiceImpl(PostRepository postRepository,
                                CommentRepository commentRepository,
                                PhotoRepository photoRepository,
                                UserRepository userRepository,
                                TripPermissionService tripPermissionService,
                                FileStorageService fileStorageService,
                                TripRepository tripRepository,
                                EntityManager entityManager,
                                MessageSource messageSource) {
        this(postRepository, commentRepository, photoRepository, userRepository,
                tripPermissionService, fileStorageService, tripRepository, entityManager, messageSource, null);
    }

    @Autowired
    public GroupPostServiceImpl(PostRepository postRepository,
                                CommentRepository commentRepository,
                                PhotoRepository photoRepository,
                                UserRepository userRepository,
                                TripPermissionService tripPermissionService,
                                FileStorageService fileStorageService,
                                TripRepository tripRepository,
                                EntityManager entityManager,
                                MessageSource messageSource,
                                @Autowired(required = false) AlbumFolderRepository albumFolderRepository) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.photoRepository = photoRepository;
        this.userRepository = userRepository;
        this.tripPermissionService = tripPermissionService;
        this.fileStorageService = fileStorageService;
        this.tripRepository = tripRepository;
        this.entityManager = entityManager;
        this.messageSource = messageSource != null ? messageSource : buildDefaultMessageSource();
        this.albumFolderRepository = albumFolderRepository;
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
    public FeedPageViewDto getFeedPage(Long tripId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        String ownerRoleLabel = msg("chat.role.owner");
        String memberRoleLabel = msg("chat.role.member");

        FeedPageViewDto view = new FeedPageViewDto();
        view.setTripId(tripId);
        view.setCurrentUserId(currentUser.getId());
        view.setCurrentUserName(currentUser.getFullName());
        view.setCurrentUserEmail(currentUser.getEmail());
        view.setCurrentUserAvatar(currentUser.getAvatarUrl());
        view.setCurrentUserInitials(ChatMessageDto.computeInitials(currentUser.getFullName()));
        view.setCurrentUserRoleLabel(memberRoleLabel);

        Long tripOwnerId = null;
        Trip trip = tripRepository != null ? tripRepository.findById(tripId).orElse(null) : null;
        if (trip != null) {
            tripOwnerId = trip.getOwnerId();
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
                view.setDateRangeLabel(trip.getStartDate().format(SHORT_DATE) + " - " + trip.getEndDate().format(FULL_DATE) + duration);
            }
        } else {
            view.setTripTitle(msg("chat.trip.fallback.title", tripId));
            view.setDestination(msg("chat.trip.fallback.destination"));
            view.setStatusCode("UPCOMING");
            view.setStatusLabel(msg("chat.trip.status.active"));
            view.setPartySize(1);
        }

        Set<Long> ownerUserIds = new HashSet<>();
        if (tripOwnerId != null) {
            ownerUserIds.add(tripOwnerId);
        }
        if (tripPermissionService.isOwner(tripId, currentUser.getId())) {
            ownerUserIds.add(currentUser.getId());
        }

        List<TripMember> activeMembers = Collections.emptyList();
        if (entityManager != null) {
            List<TripMember> queriedMembers = entityManager.createQuery(
                            "SELECT m FROM TripMember m WHERE m.tripId = :tripId AND m.status = :status ORDER BY m.joinedAt ASC",
                            TripMember.class)
                    .setParameter("tripId", tripId)
                    .setParameter("status", MemberStatus.ACTIVE)
                    .getResultList();
            if (queriedMembers != null) {
                activeMembers = queriedMembers;
                for (TripMember tm : activeMembers) {
                    if (tm.getRole() == TripRole.OWNER) {
                        ownerUserIds.add(tm.getUserId());
                    }
                }
            }
        }

        boolean isCurrentUserOwner = ownerUserIds.contains(currentUser.getId());
        view.setCurrentUserOwner(isCurrentUserOwner);
        if (isCurrentUserOwner) {
            view.setCurrentUserRoleLabel(ownerRoleLabel);
        }

        // Load only VISIBLE posts ordered newest first (UC081, DR-19)
        List<Post> rawPosts = postRepository.findByTripIdAndStatusOrderByCreatedAtDescIdDesc(tripId, PostStatus.VISIBLE);
        List<Post> visiblePosts = rawPosts == null
                ? List.of()
                : rawPosts.stream()
                .filter(p -> p != null && p.getStatus() == PostStatus.VISIBLE)
                .toList();

        List<Long> postIds = visiblePosts.stream().map(Post::getId).filter(Objects::nonNull).toList();

        Map<Long, List<Photo>> photosByPostId = new HashMap<>();
        Map<Long, List<Comment>> commentsByPostId = new HashMap<>();
        Set<Long> userIdsToFetch = new HashSet<>();

        for (TripMember tm : activeMembers) {
            userIdsToFetch.add(tm.getUserId());
        }
        for (Post p : visiblePosts) {
            userIdsToFetch.add(p.getAuthorId());
        }

        if (!postIds.isEmpty()) {
            List<Photo> postPhotos = photoRepository.findByPostIdInOrderByCreatedAtAscIdAsc(postIds);
            if (postPhotos != null) {
                for (Photo photo : postPhotos) {
                    if (photo != null && photo.getPostId() != null) {
                        photosByPostId.computeIfAbsent(photo.getPostId(), k -> new ArrayList<>()).add(photo);
                    }
                }
            }

            List<Comment> postComments = commentRepository.findByPostIdInAndStatusOrderByCreatedAtAscIdAsc(postIds, PostStatus.VISIBLE);
            if (postComments != null) {
                for (Comment comment : postComments) {
                    if (comment != null && comment.getStatus() == PostStatus.VISIBLE && comment.getPostId() != null) {
                        commentsByPostId.computeIfAbsent(comment.getPostId(), k -> new ArrayList<>()).add(comment);
                        userIdsToFetch.add(comment.getAuthorId());
                    }
                }
            }
        }

        Map<Long, User> userMap = userIdsToFetch.isEmpty()
                ? Collections.emptyMap()
                : userRepository.findAllById(userIdsToFetch).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));

        if (!activeMembers.isEmpty()) {
            List<ChatMemberViewDto> memberDtos = activeMembers.stream()
                    .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER))
                    .map(m -> {
                        User u = userMap.get(m.getUserId());
                        String fullName = u != null ? u.getFullName() : msg("chat.member.fallback.id", m.getUserId());
                        String username = u != null ? u.getUsername() : "";
                        String avatarUrl = u != null ? u.getAvatarUrl() : null;
                        boolean verified = u != null && u.isVerified();
                        boolean isOwner = m.getRole() == TripRole.OWNER || ownerUserIds.contains(m.getUserId());
                        boolean isMe = Objects.equals(m.getUserId(), currentUser.getId());
                        return new ChatMemberViewDto(
                                m.getUserId(),
                                fullName,
                                username,
                                avatarUrl,
                                ChatMessageDto.computeInitials(fullName),
                                isOwner,
                                isMe,
                                verified,
                                isOwner ? ownerRoleLabel : memberRoleLabel
                        );
                    })
                    .toList();
            view.setMembers(memberDtos);
            view.setActiveMemberCount(memberDtos.size());
            if (view.getPartySize() < memberDtos.size()) {
                view.setPartySize(memberDtos.size());
            }
        }

        String fallbackAuthor = msg("chat.member.fallback");
        List<PostViewDto> postDtos = new ArrayList<>(visiblePosts.size());
        for (Post post : visiblePosts) {
            User author = userMap.get(post.getAuthorId());
            String authorName = author != null ? author.getFullName() : fallbackAuthor;
            String authorAvatar = author != null ? author.getAvatarUrl() : null;
            boolean authorOwner = ownerUserIds.contains(post.getAuthorId());
            boolean canManagePost = isCurrentUserOwner || Objects.equals(post.getAuthorId(), currentUser.getId());

            List<PhotoViewDto> photoDtos = photosByPostId.getOrDefault(post.getId(), Collections.emptyList())
                    .stream()
                    .map(photo -> new PhotoViewDto(
                            photo.getId(),
                            photo.getTripId(),
                            photo.getPostId(),
                            photo.getUploadedBy(),
                            "/trips/" + tripId + "/posts/photos/" + photo.getId(),
                            photo.getCaption()
                    ))
                    .toList();

            List<CommentViewDto> commentDtos = commentsByPostId.getOrDefault(post.getId(), Collections.emptyList())
                    .stream()
                    .map(comment -> {
                        User commentAuthor = userMap.get(comment.getAuthorId());
                        String commentAuthorName = commentAuthor != null ? commentAuthor.getFullName() : fallbackAuthor;
                        String commentAuthorAvatar = commentAuthor != null ? commentAuthor.getAvatarUrl() : null;
                        boolean commentAuthorOwner = ownerUserIds.contains(comment.getAuthorId());
                        boolean canManageComment = isCurrentUserOwner || Objects.equals(comment.getAuthorId(), currentUser.getId());
                        return new CommentViewDto(
                                comment.getId(),
                                comment.getPostId(),
                                comment.getAuthorId(),
                                commentAuthorName,
                                commentAuthorAvatar,
                                ChatMessageDto.computeInitials(commentAuthorName),
                                commentAuthorOwner ? ownerRoleLabel : memberRoleLabel,
                                commentAuthorOwner,
                                comment.getContent(),
                                comment.getCreatedAt(),
                                canManageComment
                        );
                    })
                    .toList();

            postDtos.add(new PostViewDto(
                    post.getId(),
                    post.getTripId(),
                    post.getAuthorId(),
                    authorName,
                    authorAvatar,
                    ChatMessageDto.computeInitials(authorName),
                    authorOwner ? ownerRoleLabel : memberRoleLabel,
                    authorOwner,
                    post.getContent(),
                    post.getCreatedAt(),
                    canManagePost,
                    photoDtos,
                    commentDtos
            ));
        }

        view.setPosts(postDtos);
        view.setAlbumPhotoCount((int) photoRepository.countByTripId(tripId));
        return view;
    }

    @Override
    @Transactional
    public PostViewDto createPost(Long tripId, String currentUserEmail, CreatePostForm form, List<MultipartFile> photos) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        String trimmedContent = form != null && form.getContent() != null
                ? form.getContent().replace("\r\n", "\n").replace("\r", "\n").trim()
                : "";
        List<MultipartFile> selectedPhotos = extractSelectedPhotos(photos);

        // Rule 3 (UC082): Must have text content or at least one valid photo
        if (!StringUtils.hasText(trimmedContent) && selectedPhotos.isEmpty()) {
            throw new BusinessException(msg("community.MSG02"));
        }
        // DEF-76: guard against oversized posts causing DB truncation HTTP 500
        if (trimmedContent.length() > MAX_POST_CONTENT) {
            throw new BusinessException(POST_TOO_LONG);
        }

        if (selectedPhotos.size() > MAX_PHOTOS_PER_POST) {
            throw new BusinessException(msg("post.photos.max"));
        }

        // Validate every photo (extension, Content-Type, <= 5MB, and magic bytes) before storing
        for (MultipartFile photo : selectedPhotos) {
            validatePostPhoto(photo);
        }

        // Photo-only posts store empty string "" as content (posts.content is TEXT NOT NULL)
        String contentToStore = StringUtils.hasText(trimmedContent) ? trimmedContent : "";
        Post post = new Post(tripId, currentUser.getId(), contentToStore);
        Post savedPost = postRepository.save(post);
        if (savedPost.getCreatedAt() == null) {
            savedPost.setCreatedAt(LocalDateTime.now());
        }

        List<PhotoViewDto> savedPhotoDtos = new ArrayList<>(selectedPhotos.size());
        String folder = "trips/" + tripId + "/posts";
        for (MultipartFile photo : selectedPhotos) {
            StoredFile stored;
            try {
                stored = fileStorageService.store(photo, folder, POST_IMAGE_RULES);
            } catch (FileStorageException ex) {
                throw new BusinessException(msg("community.MSG04"));
            }
            Photo photoEntity = new Photo(tripId, currentUser.getId(), savedPost.getId(), stored.path(), null);
            Photo savedPhoto = photoRepository.save(photoEntity);
            Long photoId = savedPhoto != null ? savedPhoto.getId() : null;
            savedPhotoDtos.add(new PhotoViewDto(
                    photoId,
                    tripId,
                    savedPost.getId(),
                    currentUser.getId(),
                    photoId != null ? "/trips/" + tripId + "/posts/photos/" + photoId : "",
                    null
            ));
        }

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        return new PostViewDto(
                savedPost.getId(),
                tripId,
                currentUser.getId(),
                currentUser.getFullName(),
                currentUser.getAvatarUrl(),
                ChatMessageDto.computeInitials(currentUser.getFullName()),
                isOwner ? msg("chat.role.owner") : msg("chat.role.member"),
                isOwner,
                savedPost.getContent(),
                savedPost.getCreatedAt(),
                true,
                savedPhotoDtos,
                Collections.emptyList()
        );
    }

    @Override
    @Transactional
    public PostViewDto editPost(Long tripId, Long postId, String currentUserEmail, EditPostForm form) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Post post = getVisiblePostInTrip(tripId, postId);
        requireAuthorOrTripOwner(tripId, post.getAuthorId(), currentUser.getId());

        String trimmedContent = form != null && form.getContent() != null
                ? form.getContent().replace("\r\n", "\n").replace("\r", "\n").trim()
                : "";
        if (!StringUtils.hasText(trimmedContent)) {
            throw new BusinessException(msg("community.MSG02"));
        }
        // DEF-76: the same 5,000-character limit as a new post
        if (trimmedContent.length() > MAX_POST_CONTENT) {
            throw new BusinessException(POST_TOO_LONG);
        }

        post.setContent(trimmedContent);
        Post saved = postRepository.save(post);
        Post target = saved != null ? saved : post;

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        return new PostViewDto(
                target.getId(),
                target.getTripId(),
                target.getAuthorId(),
                currentUser.getFullName(),
                currentUser.getAvatarUrl(),
                ChatMessageDto.computeInitials(currentUser.getFullName()),
                isOwner ? msg("chat.role.owner") : msg("chat.role.member"),
                isOwner,
                target.getContent(),
                target.getCreatedAt(),
                true,
                Collections.emptyList(),
                Collections.emptyList()
        );
    }

    @Override
    @Transactional
    public void deletePost(Long tripId, Long postId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Post post = getVisiblePostInTrip(tripId, postId);
        requireAuthorOrTripOwner(tripId, post.getAuthorId(), currentUser.getId());

        List<Photo> attachedPhotos = photoRepository.findByPostIdOrderByCreatedAtAscIdAsc(postId);
        if (attachedPhotos != null) {
            for (Photo photo : attachedPhotos) {
                if (photo != null && StringUtils.hasText(photo.getFilePath())) {
                    fileStorageService.delete(normalizeStoragePath(photo.getFilePath()));
                }
            }
        }

        commentRepository.deleteByPostId(postId);
        photoRepository.deleteByPostId(postId);
        postRepository.delete(post);
    }

    @Override
    @Transactional
    public CommentViewDto addComment(Long tripId, Long postId, String currentUserEmail, CommentForm form) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Post post = getVisiblePostInTrip(tripId, postId);
        String validContent = validateCommentContent(form);

        Comment comment = new Comment(post.getId(), currentUser.getId(), validContent);
        Comment saved = commentRepository.save(comment);
        Comment target = saved != null ? saved : comment;
        if (target.getCreatedAt() == null) {
            target.setCreatedAt(LocalDateTime.now());
        }

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        return new CommentViewDto(
                target.getId(),
                post.getId(),
                currentUser.getId(),
                currentUser.getFullName(),
                currentUser.getAvatarUrl(),
                ChatMessageDto.computeInitials(currentUser.getFullName()),
                isOwner ? msg("chat.role.owner") : msg("chat.role.member"),
                isOwner,
                target.getContent(),
                target.getCreatedAt(),
                true
        );
    }

    @Override
    @Transactional
    public CommentViewDto editComment(Long tripId, Long postId, Long commentId, String currentUserEmail, CommentForm form) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Comment comment = getVisibleCommentInTrip(tripId, postId, commentId);
        requireAuthorOrTripOwner(tripId, comment.getAuthorId(), currentUser.getId());

        String validContent = validateCommentContent(form);
        comment.setContent(validContent);
        Comment saved = commentRepository.save(comment);
        Comment target = saved != null ? saved : comment;

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        return new CommentViewDto(
                target.getId(),
                target.getPostId(),
                target.getAuthorId(),
                currentUser.getFullName(),
                currentUser.getAvatarUrl(),
                ChatMessageDto.computeInitials(currentUser.getFullName()),
                isOwner ? msg("chat.role.owner") : msg("chat.role.member"),
                isOwner,
                target.getContent(),
                target.getCreatedAt(),
                true
        );
    }

    @Override
    @Transactional
    public void deleteComment(Long tripId, Long postId, Long commentId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Comment comment = getVisibleCommentInTrip(tripId, postId, commentId);
        requireAuthorOrTripOwner(tripId, comment.getAuthorId(), currentUser.getId());

        commentRepository.delete(comment);
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadPostPhoto(Long tripId, Long photoId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Photo photo = photoRepository.findByIdAndTripId(photoId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("photo.not.found")));

        if (photo.getPostId() != null) {
            Post post = postRepository.findByIdAndTripId(photo.getPostId(), tripId)
                    .orElseThrow(() -> new NotFoundException(msg("photo.not.found")));
            if (post.getStatus() != PostStatus.VISIBLE) {
                throw new NotFoundException(msg("photo.not.found"));
            }
        }

        String normalizedPath = normalizeStoragePath(photo.getFilePath());
        if (!StringUtils.hasText(normalizedPath) || normalizedPath.contains("..")) {
            throw new FileStorageException(msg("message.attachment.invalid.path"));
        }

        try {
            return fileStorageService.load(normalizedPath);
        } catch (FileStorageException ex) {
            if (normalizedPath.startsWith("posts/sample-")) {
                return new ByteArrayResource(FALLBACK_SAMPLE_JPEG);
            }
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public AlbumPageViewDto getAlbumPage(Long tripId, String currentUserEmail) {
        return getAlbumPage(tripId, null, currentUserEmail);
    }

    @Override
    @Transactional
    public AlbumPageViewDto getAlbumPage(Long tripId, Long folderId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        String ownerRoleLabel = msg("chat.role.owner");
        String memberRoleLabel = msg("chat.role.member");

        AlbumPageViewDto view = new AlbumPageViewDto();
        view.setTripId(tripId);
        view.setCurrentUserId(currentUser.getId());
        view.setCurrentUserName(currentUser.getFullName());
        view.setCurrentUserEmail(currentUser.getEmail());
        view.setCurrentUserAvatar(currentUser.getAvatarUrl());
        view.setCurrentUserInitials(ChatMessageDto.computeInitials(currentUser.getFullName()));
        view.setCurrentUserRoleLabel(memberRoleLabel);

        Long tripOwnerId = null;
        Trip trip = tripRepository != null ? tripRepository.findById(tripId).orElse(null) : null;
        if (trip != null) {
            tripOwnerId = trip.getOwnerId();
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
                view.setDateRangeLabel(trip.getStartDate().format(SHORT_DATE) + " - " + trip.getEndDate().format(FULL_DATE) + duration);
            }
        } else {
            view.setTripTitle(msg("chat.trip.fallback.title", tripId));
            view.setDestination(msg("chat.trip.fallback.destination"));
            view.setStatusCode("UPCOMING");
            view.setStatusLabel(msg("chat.trip.status.active"));
            view.setPartySize(1);
        }

        Set<Long> ownerUserIds = new HashSet<>();
        if (tripOwnerId != null) {
            ownerUserIds.add(tripOwnerId);
        }
        if (tripPermissionService.isOwner(tripId, currentUser.getId())) {
            ownerUserIds.add(currentUser.getId());
        }

        List<TripMember> activeMembers = Collections.emptyList();
        if (entityManager != null) {
            List<TripMember> queriedMembers = entityManager.createQuery(
                            "SELECT m FROM TripMember m WHERE m.tripId = :tripId AND m.status = :status ORDER BY m.joinedAt ASC",
                            TripMember.class)
                    .setParameter("tripId", tripId)
                    .setParameter("status", MemberStatus.ACTIVE)
                    .getResultList();
            if (queriedMembers != null) {
                activeMembers = queriedMembers;
                for (TripMember tm : activeMembers) {
                    if (tm.getRole() == TripRole.OWNER) {
                        ownerUserIds.add(tm.getUserId());
                    }
                }
            }
        }

        boolean isCurrentUserOwner = ownerUserIds.contains(currentUser.getId());
        view.setCurrentUserOwner(isCurrentUserOwner);
        if (isCurrentUserOwner) {
            view.setCurrentUserRoleLabel(ownerRoleLabel);
        }

        // Folder management (UC157)
        AlbumFolder defaultFolder = null;
        Map<Long, String> folderNames = new HashMap<>();
        if (albumFolderRepository != null) {
            defaultFolder = getOrCreateDefaultFolder(tripId, tripOwnerId != null ? tripOwnerId : currentUser.getId());
            if (defaultFolder != null && defaultFolder.getId() != null) {
                try {
                    photoRepository.assignNullFolderPhotos(tripId, defaultFolder.getId());
                } catch (Exception ignored) {
                }
            }

            List<AlbumFolder> folderEntities = albumFolderRepository.findByTripIdOrderByIsDefaultDescCreatedAtAscIdAsc(tripId);
            List<AlbumFolderViewDto> folderDtos = new ArrayList<>();
            for (AlbumFolder f : folderEntities) {
                folderNames.put(f.getId(), f.getName());
                long pCount = photoRepository.countByTripIdAndFolderId(tripId, f.getId());
                boolean canEdit = !f.isDefault() && (isCurrentUserOwner || Objects.equals(f.getCreatedBy(), currentUser.getId()));
                boolean canDelete = !f.isDefault() && (isCurrentUserOwner || Objects.equals(f.getCreatedBy(), currentUser.getId()));
                folderDtos.add(new AlbumFolderViewDto(
                        f.getId(),
                        f.getTripId(),
                        f.getName(),
                        f.getCreatedBy(),
                        "",
                        f.isDefault(),
                        pCount,
                        canEdit,
                        canDelete,
                        f.getCreatedAt()
                ));
            }
            view.setFolders(folderDtos);
        }

        long totalPhotos = photoRepository.countByTripId(tripId);
        view.setTotalPhotoCount(totalPhotos);

        // Determine photos to load based on folder filter
        List<Photo> rawPhotos;
        if (folderId != null) {
            rawPhotos = photoRepository.findByTripIdAndFolderIdOrderByCreatedAtDescIdDesc(tripId, folderId);
            view.setSelectedFolderId(folderId);
            view.setSelectedFolderName(folderNames.getOrDefault(folderId, ""));
            view.setViewingAll(false);
        } else {
            rawPhotos = photoRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId);
            view.setViewingAll(true);
            view.setSelectedFolderName(msg("album.folder.all"));
        }

        List<Photo> albumPhotos = rawPhotos == null
                ? List.of()
                : rawPhotos.stream().filter(Objects::nonNull).toList();

        Set<Long> userIdsToFetch = new HashSet<>();
        for (TripMember tm : activeMembers) {
            userIdsToFetch.add(tm.getUserId());
        }
        for (Photo photo : albumPhotos) {
            if (photo.getUploadedBy() != null) {
                userIdsToFetch.add(photo.getUploadedBy());
            }
        }

        Map<Long, User> userMap = userIdsToFetch.isEmpty()
                ? Collections.emptyMap()
                : userRepository.findAllById(userIdsToFetch).stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));

        if (!activeMembers.isEmpty()) {
            List<ChatMemberViewDto> memberDtos = activeMembers.stream()
                    .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER))
                    .map(m -> {
                        User u = userMap.get(m.getUserId());
                        String fullName = u != null ? u.getFullName() : msg("chat.member.fallback.id", m.getUserId());
                        String username = u != null ? u.getUsername() : "";
                        String avatarUrl = u != null ? u.getAvatarUrl() : null;
                        boolean verified = u != null && u.isVerified();
                        boolean isOwner = m.getRole() == TripRole.OWNER || ownerUserIds.contains(m.getUserId());
                        boolean isMe = Objects.equals(m.getUserId(), currentUser.getId());
                        return new ChatMemberViewDto(
                                m.getUserId(),
                                fullName,
                                username,
                                avatarUrl,
                                ChatMessageDto.computeInitials(fullName),
                                isOwner,
                                isMe,
                                verified,
                                isOwner ? ownerRoleLabel : memberRoleLabel
                        );
                    })
                    .toList();
            view.setMembers(memberDtos);
            view.setActiveMemberCount(memberDtos.size());
            if (view.getPartySize() < memberDtos.size()) {
                view.setPartySize(memberDtos.size());
            }
        }

        String fallbackUploader = msg("chat.member.fallback");
        List<PhotoViewDto> photoDtos = new ArrayList<>(albumPhotos.size());
        for (Photo photo : albumPhotos) {
            User uploader = userMap.get(photo.getUploadedBy());
            String uploaderName = uploader != null ? uploader.getFullName() : fallbackUploader;
            String uploaderAvatar = uploader != null ? uploader.getAvatarUrl() : null;
            boolean uploaderOwner = ownerUserIds.contains(photo.getUploadedBy());
            boolean canDelete = isCurrentUserOwner || Objects.equals(photo.getUploadedBy(), currentUser.getId());

            PhotoViewDto pDto = new PhotoViewDto(
                    photo.getId(),
                    photo.getTripId(),
                    photo.getPostId(),
                    photo.getUploadedBy(),
                    uploaderName,
                    uploaderAvatar,
                    ChatMessageDto.computeInitials(uploaderName),
                    uploaderOwner ? ownerRoleLabel : memberRoleLabel,
                    uploaderOwner,
                    "/trips/" + tripId + "/album/photos/" + photo.getId() + "/file",
                    photo.getCaption(),
                    photo.getCreatedAt(),
                    canDelete
            );
            pDto.setFolderId(photo.getFolderId());
            if (photo.getFolderId() != null) {
                pDto.setFolderName(folderNames.get(photo.getFolderId()));
            }
            photoDtos.add(pDto);
        }

        view.setPhotos(photoDtos);
        List<Post> visiblePosts = postRepository.findByTripIdAndStatusOrderByCreatedAtDescIdDesc(tripId, PostStatus.VISIBLE);
        view.setPostCount(visiblePosts != null ? visiblePosts.size() : 0);
        return view;
    }

    @Override
    @Transactional
    public List<PhotoViewDto> uploadAlbumPhotos(Long tripId, String currentUserEmail, List<MultipartFile> photos) {
        return uploadAlbumPhotos(tripId, null, currentUserEmail, photos);
    }

    @Override
    @Transactional
    public List<PhotoViewDto> uploadAlbumPhotos(Long tripId, Long folderId, String currentUserEmail, List<MultipartFile> photos) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        List<MultipartFile> selectedPhotos = extractSelectedPhotos(photos);

        // Rule 3 (UC089): Must select at least one file
        if (selectedPhotos.isEmpty()) {
            throw new BusinessException(msg("community.MSG02"));
        }

        if (selectedPhotos.size() > MAX_PHOTOS_PER_POST) {
            throw new BusinessException(msg("album.photos.max"));
        }

        // Validate ALL files first (all-or-nothing batch validation: if any file is invalid, nothing is saved)
        for (MultipartFile photo : selectedPhotos) {
            validatePostPhoto(photo);
        }

        // Resolve target folder (UC157 + DEF-77: if folder was concurrently deleted, fall back to "Chung")
        Long targetFolderId = folderId;
        if (albumFolderRepository != null) {
            boolean folderMissing = targetFolderId == null
                    || albumFolderRepository.findByIdAndTripId(targetFolderId, tripId).isEmpty();
            if (folderMissing) {
                AlbumFolder defaultFolder = getOrCreateDefaultFolder(tripId, currentUser.getId());
                targetFolderId = defaultFolder != null ? defaultFolder.getId() : null;
            }
        }

        String folder = "trips/" + tripId + "/album";
        List<StoredFile> storedFiles = new ArrayList<>(selectedPhotos.size());
        for (MultipartFile photo : selectedPhotos) {
            try {
                StoredFile stored = fileStorageService.store(photo, folder, POST_IMAGE_RULES);
                storedFiles.add(stored);
            } catch (FileStorageException ex) {
                for (StoredFile alreadyStored : storedFiles) {
                    if (alreadyStored != null && StringUtils.hasText(alreadyStored.path())) {
                        fileStorageService.delete(normalizeStoragePath(alreadyStored.path()));
                    }
                }
                throw new BusinessException(msg("community.MSG04"));
            }
        }

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        String roleLabel = isOwner ? msg("chat.role.owner") : msg("chat.role.member");
        String initials = ChatMessageDto.computeInitials(currentUser.getFullName());

        List<PhotoViewDto> savedDtos = new ArrayList<>(storedFiles.size());
        for (StoredFile stored : storedFiles) {
            Photo photoEntity = new Photo(tripId, currentUser.getId(), null, targetFolderId, stored.path(), null);
            Photo savedPhoto = photoRepository.save(photoEntity);
            Photo target = savedPhoto != null ? savedPhoto : photoEntity;
            if (target.getCreatedAt() == null) {
                target.setCreatedAt(LocalDateTime.now());
            }
            Long photoId = target.getId();
            PhotoViewDto pDto = new PhotoViewDto(
                    photoId,
                    tripId,
                    null,
                    currentUser.getId(),
                    currentUser.getFullName(),
                    currentUser.getAvatarUrl(),
                    initials,
                    roleLabel,
                    isOwner,
                    photoId != null ? "/trips/" + tripId + "/album/photos/" + photoId + "/file" : "",
                    null,
                    target.getCreatedAt(),
                    true
            );
            pDto.setFolderId(targetFolderId);
            savedDtos.add(pDto);
        }

        return savedDtos;
    }

    @Override
    @Transactional
    public AlbumFolderViewDto createFolder(Long tripId, String currentUserEmail, String name) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        if (!StringUtils.hasText(name) || name.trim().length() > 50) {
            throw new BusinessException(msg("community.MSG02"));
        }
        String cleanName = name.trim();

        if (albumFolderRepository != null && albumFolderRepository.existsByTripIdAndName(tripId, cleanName)) {
            throw new BusinessException(msg("album.folder.exists"));
        }

        AlbumFolder folder = new AlbumFolder(tripId, cleanName, currentUser.getId(), false);
        if (albumFolderRepository != null) {
            folder = albumFolderRepository.save(folder);
        }
        return new AlbumFolderViewDto(
                folder.getId(),
                folder.getTripId(),
                folder.getName(),
                folder.getCreatedBy(),
                currentUser.getFullName(),
                folder.isDefault(),
                0,
                true,
                true,
                folder.getCreatedAt()
        );
    }

    @Override
    @Transactional
    public AlbumFolderViewDto renameFolder(Long tripId, Long folderId, String currentUserEmail, String newName) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        if (albumFolderRepository == null) {
            throw new NotFoundException("Album folder repository not available");
        }

        AlbumFolder folder = albumFolderRepository.findByIdAndTripId(folderId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("community.MSG01")));

        if (folder.isDefault()) {
            throw new BusinessException(msg("album.folder.default.cannot_modify"));
        }

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        boolean isCreator = Objects.equals(folder.getCreatedBy(), currentUser.getId());
        if (!isOwner && !isCreator) {
            throw new AccessDeniedException(msg("community.MSG07"));
        }

        if (!StringUtils.hasText(newName) || newName.trim().length() > 50) {
            throw new BusinessException(msg("community.MSG02"));
        }
        String cleanName = newName.trim();

        if (!cleanName.equalsIgnoreCase(folder.getName()) && albumFolderRepository.existsByTripIdAndName(tripId, cleanName)) {
            throw new BusinessException(msg("album.folder.exists"));
        }

        folder.setName(cleanName);
        albumFolderRepository.save(folder);

        long pCount = photoRepository.countByTripIdAndFolderId(tripId, folder.getId());
        return new AlbumFolderViewDto(
                folder.getId(),
                folder.getTripId(),
                folder.getName(),
                folder.getCreatedBy(),
                currentUser.getFullName(),
                folder.isDefault(),
                pCount,
                true,
                true,
                folder.getCreatedAt()
        );
    }

    @Override
    @Transactional
    public void deleteFolder(Long tripId, Long folderId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        if (albumFolderRepository == null) {
            return;
        }

        AlbumFolder folder = albumFolderRepository.findByIdAndTripId(folderId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("community.MSG01")));

        if (folder.isDefault()) {
            throw new BusinessException(msg("album.folder.default.cannot_modify"));
        }

        boolean isOwner = isTripOwner(tripId, currentUser.getId());
        boolean isCreator = Objects.equals(folder.getCreatedBy(), currentUser.getId());
        if (!isOwner && !isCreator) {
            throw new AccessDeniedException(msg("community.MSG07"));
        }

        // Migrate all photos in this folder to the default 'Chung' folder (Safe deletion rule)
        AlbumFolder defaultFolder = getOrCreateDefaultFolder(tripId, currentUser.getId());
        if (defaultFolder != null && defaultFolder.getId() != null) {
            photoRepository.movePhotosToFolder(tripId, folderId, defaultFolder.getId());
        }

        albumFolderRepository.delete(folder);
    }

    @Transactional
    public AlbumFolder getOrCreateDefaultFolder(Long tripId, Long userId) {
        if (albumFolderRepository == null) {
            return new AlbumFolder(tripId, "Chung", userId, true);
        }
        return albumFolderRepository.findByTripIdAndIsDefaultTrue(tripId)
                .orElseGet(() -> {
                    AlbumFolder folder = new AlbumFolder(tripId, "Chung", userId, true);
                    try {
                        return albumFolderRepository.save(folder);
                    } catch (Exception e) {
                        return albumFolderRepository.findByTripIdAndIsDefaultTrue(tripId).orElse(folder);
                    }
                });
    }

    @Override
    @Transactional
    public void deleteAlbumPhoto(Long tripId, Long photoId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Photo photo = photoRepository.findByIdAndTripId(photoId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("photo.not.found")));

        // Rule 4 (UC090): Only the uploader or the trip owner can delete
        requireAuthorOrTripOwner(tripId, photo.getUploadedBy(), currentUser.getId());

        if (StringUtils.hasText(photo.getFilePath())) {
            fileStorageService.delete(normalizeStoragePath(photo.getFilePath()));
        }

        // Delete only the photo row; if attached to a post (post_id != null), the post remains intact (UC090)
        photoRepository.delete(photo);
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadAlbumPhoto(Long tripId, Long photoId, String currentUserEmail) {
        User currentUser = getCurrentUser(currentUserEmail);
        requireActiveMember(tripId, currentUser.getId());

        Photo photo = photoRepository.findByIdAndTripId(photoId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("photo.not.found")));

        String normalizedPath = normalizeStoragePath(photo.getFilePath());
        if (!StringUtils.hasText(normalizedPath) || normalizedPath.contains("..")) {
            throw new FileStorageException(msg("message.attachment.invalid.path"));
        }

        try {
            return fileStorageService.load(normalizedPath);
        } catch (FileStorageException ex) {
            if (normalizedPath.startsWith("posts/sample-")) {
                return new ByteArrayResource(FALLBACK_SAMPLE_JPEG);
            }
            throw ex;
        }
    }

    private List<MultipartFile> extractSelectedPhotos(List<MultipartFile> photos) {
        if (photos == null || photos.isEmpty()) {
            return Collections.emptyList();
        }
        List<MultipartFile> selected = new ArrayList<>();
        for (MultipartFile file : photos) {
            if (file == null) {
                continue;
            }
            if (file.isEmpty() && !StringUtils.hasText(file.getOriginalFilename())) {
                continue;
            }
            selected.add(file);
        }
        return selected;
    }

    private void validatePostPhoto(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0 || file.getSize() > MAX_PHOTO_BYTES) {
            throw new BusinessException(msg("community.MSG04"));
        }

        String originalFilename = file.getOriginalFilename();
        if (!StringUtils.hasText(originalFilename)) {
            throw new BusinessException(msg("community.MSG04"));
        }

        String lowerName = originalFilename.trim().toLowerCase(Locale.ROOT);
        boolean isJpgExt = lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg");
        boolean isPngExt = lowerName.endsWith(".png");
        if (!isJpgExt && !isPngExt) {
            throw new BusinessException(msg("community.MSG04"));
        }

        String contentType = file.getContentType();
        if (!StringUtils.hasText(contentType)) {
            throw new BusinessException(msg("community.MSG04"));
        }
        String normalizedMime = contentType.trim().toLowerCase(Locale.ROOT);
        if ("image/jpg".equals(normalizedMime)) {
            normalizedMime = "image/jpeg";
        }

        if (isJpgExt && !"image/jpeg".equals(normalizedMime)) {
            throw new BusinessException(msg("community.MSG04"));
        }
        if (isPngExt && !"image/png".equals(normalizedMime)) {
            throw new BusinessException(msg("community.MSG04"));
        }

        byte[] header = new byte[8];
        int bytesRead;
        try (InputStream is = file.getInputStream()) {
            bytesRead = is.read(header);
        } catch (IOException ex) {
            throw new BusinessException(msg("community.MSG04"));
        }

        if (isJpgExt) {
            if (bytesRead < 3
                    || (header[0] & 0xFF) != 0xFF
                    || (header[1] & 0xFF) != 0xD8
                    || (header[2] & 0xFF) != 0xFF) {
                throw new BusinessException(msg("community.MSG04"));
            }
        } else {
            if (bytesRead < 8
                    || (header[0] & 0xFF) != 0x89
                    || (header[1] & 0xFF) != 0x50
                    || (header[2] & 0xFF) != 0x4E
                    || (header[3] & 0xFF) != 0x47
                    || (header[4] & 0xFF) != 0x0D
                    || (header[5] & 0xFF) != 0x0A
                    || (header[6] & 0xFF) != 0x1A
                    || (header[7] & 0xFF) != 0x0A) {
                throw new BusinessException(msg("community.MSG04"));
            }
        }
    }

    private String validateCommentContent(CommentForm form) {
        String trimmed = form != null && form.getContent() != null ? form.getContent().trim() : "";
        if (!StringUtils.hasText(trimmed)) {
            throw new BusinessException(msg("community.MSG02"));
        }
        if (trimmed.length() > MAX_COMMENT_LENGTH) {
            throw new BusinessException(msg("community.MSG03"));
        }
        return trimmed;
    }

    private Post getVisiblePostInTrip(Long tripId, Long postId) {
        Post post = postRepository.findByIdAndTripId(postId, tripId)
                .orElseThrow(() -> new NotFoundException(msg("post.not.found")));
        if (post.getStatus() != PostStatus.VISIBLE) {
            throw new NotFoundException(msg("post.not.found"));
        }
        return post;
    }

    private Comment getVisibleCommentInTrip(Long tripId, Long postId, Long commentId) {
        Comment comment;
        if (postId != null) {
            comment = commentRepository.findByIdAndPostId(commentId, postId)
                    .orElseThrow(() -> new NotFoundException(msg("comment.not.found")));
        } else {
            comment = commentRepository.findById(commentId)
                    .orElseThrow(() -> new NotFoundException(msg("comment.not.found")));
        }
        if (comment.getStatus() != PostStatus.VISIBLE) {
            throw new NotFoundException(msg("comment.not.found"));
        }
        getVisiblePostInTrip(tripId, comment.getPostId());
        return comment;
    }

    private void requireActiveMember(Long tripId, Long userId) {
        try {
            tripPermissionService.requireMember(tripId, userId);
        } catch (AccessDeniedException ex) {
            throw new AccessDeniedException(msg("community.MSG07"));
        }
    }

    private void requireAuthorOrTripOwner(Long tripId, Long resourceAuthorId, Long currentUserId) {
        if (Objects.equals(resourceAuthorId, currentUserId)) {
            return;
        }
        if (isTripOwner(tripId, currentUserId)) {
            return;
        }
        throw new AccessDeniedException(msg("community.MSG07"));
    }

    private boolean isTripOwner(Long tripId, Long userId) {
        if (tripPermissionService.isOwner(tripId, userId)) {
            return true;
        }
        if (tripRepository != null) {
            return tripRepository.findById(tripId)
                    .map(t -> Objects.equals(t.getOwnerId(), userId))
                    .orElse(false);
        }
        return false;
    }

    private User getCurrentUser(String email) {
        if (!StringUtils.hasText(email)) {
            throw new AccessDeniedException(msg("community.MSG07"));
        }
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new NotFoundException(msg("message.user.not.found", email)));
    }

    private static String normalizeStoragePath(String rawPath) {
        if (!StringUtils.hasText(rawPath)) {
            return "";
        }
        String trimmed = rawPath.trim().replace('\\', '/');
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        if (trimmed.startsWith("uploads/")) {
            trimmed = trimmed.substring("uploads/".length());
        }
        return trimmed;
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
}

