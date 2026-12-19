package com.vietmate.community;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.CommentForm;
import com.vietmate.community.dto.CommentViewDto;
import com.vietmate.community.dto.CreatePostForm;
import com.vietmate.community.dto.EditPostForm;
import com.vietmate.community.dto.FeedPageViewDto;
import com.vietmate.community.dto.PhotoViewDto;
import com.vietmate.community.dto.PostViewDto;
import com.vietmate.community.entity.Comment;
import com.vietmate.community.entity.Photo;
import com.vietmate.community.entity.Post;
import com.vietmate.community.entity.PostStatus;
import com.vietmate.community.repository.CommentRepository;
import com.vietmate.community.repository.PhotoRepository;
import com.vietmate.community.repository.PostRepository;
import com.vietmate.community.service.GroupPostService;
import com.vietmate.community.service.impl.GroupPostServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupPostServiceTest {

    private static final byte[] VALID_JPEG_BYTES = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46
    };

    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D
    };

    @Mock
    private PostRepository postRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PhotoRepository photoRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private TripPermissionService tripPermissionService;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private TripRepository tripRepository;

    @Mock
    private EntityManager entityManager;

    @Mock
    private TypedQuery<TripMember> memberQuery;

    private GroupPostService groupPostService;

    private User ownerUser;       // an.nguyen (id=2), owner of Trip 1
    private User memberBinh;      // binh.tran (id=3), active member of Trip 1
    private User memberDung;      // dung.pham (id=5), active in Trip 1, LEFT in Trip 3
    private User outsiderChi;     // chi.le (id=4), not in Trip 1

    @BeforeEach
    void setUp() {
        groupPostService = new GroupPostServiceImpl(
                postRepository,
                commentRepository,
                photoRepository,
                userRepository,
                tripPermissionService,
                fileStorageService,
                tripRepository,
                entityManager,
                null
        );

        ownerUser = new User();
        ownerUser.setId(2L);
        ownerUser.setEmail("an.nguyen@gmail.com");
        ownerUser.setUsername("annguyen");
        ownerUser.setFullName("An Nguyễn");
        ownerUser.setVerified(true);

        memberBinh = new User();
        memberBinh.setId(3L);
        memberBinh.setEmail("binh.tran@gmail.com");
        memberBinh.setUsername("binhtran");
        memberBinh.setFullName("Bình Trần");
        memberBinh.setVerified(true);

        memberDung = new User();
        memberDung.setId(5L);
        memberDung.setEmail("dung.pham@gmail.com");
        memberDung.setUsername("dungpham");
        memberDung.setFullName("Dũng Phạm");
        memberDung.setVerified(false);

        outsiderChi = new User();
        outsiderChi.setId(4L);
        outsiderChi.setEmail("chi.le@gmail.com");
        outsiderChi.setUsername("chile");
        outsiderChi.setFullName("Chi Lê");
        outsiderChi.setVerified(false);
    }

    // =========================================================================
    // RULE 1 & RULE 2: Access Control (ACTIVE vs LEFT/REMOVED/Outsider) & View Feed (UC081, DR-18, DR-19)
    // =========================================================================

    @Test
    @DisplayName("Rule 1 & 2 (Valid): Active member views only VISIBLE posts newest first with attached photos and VISIBLE comments")
    void shouldReturnOnlyVisiblePostsOrderedNewestFirstWithPhotosAndVisibleComments() {
        Long tripId = 1L;
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());
        when(tripPermissionService.isOwner(tripId, ownerUser.getId())).thenReturn(true);

        Trip trip = new Trip();
        trip.setId(tripId);
        trip.setOwnerId(ownerUser.getId());
        trip.setTitle("Đà Nẵng – Hội An 4 ngày");
        trip.setDestination("Đà Nẵng");
        trip.setStartDate(LocalDate.of(2026, 9, 1));
        trip.setEndDate(LocalDate.of(2026, 9, 4));
        trip.setPartySize((byte) 5);
        trip.setStatus(TripStatus.COMPLETED);
        when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));

        TripMember tmOwner = new TripMember(tripId, ownerUser.getId(), TripRole.OWNER);
        TripMember tmBinh = new TripMember(tripId, memberBinh.getId(), TripRole.MEMBER);
        when(entityManager.createQuery(anyString(), eq(TripMember.class))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("tripId"), eq(tripId))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("status"), eq(MemberStatus.ACTIVE))).thenReturn(memberQuery);
        when(memberQuery.getResultList()).thenReturn(List.of(tmOwner, tmBinh));

        // Post 2 (newer) and Post 1 (older), plus Post 4 (HIDDEN — must be filtered out)
        Post post2 = new Post(tripId, memberBinh.getId(), "Cao lầu Hội An ngon nhất từng ăn!");
        post2.setId(2L);
        post2.setStatus(PostStatus.VISIBLE);
        post2.setCreatedAt(LocalDateTime.now().minusDays(38));

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê đẹp không tả nổi");
        post1.setId(1L);
        post1.setStatus(PostStatus.VISIBLE);
        post1.setCreatedAt(LocalDateTime.now().minusDays(40));

        Post hiddenPost4 = new Post(tripId, 6L, "Bán tour giá rẻ, inbox ngay!!!");
        hiddenPost4.setId(4L);
        hiddenPost4.setStatus(PostStatus.HIDDEN);
        hiddenPost4.setCreatedAt(LocalDateTime.now().minusDays(37));

        when(postRepository.findByTripIdAndStatusOrderByCreatedAtDescIdDesc(tripId, PostStatus.VISIBLE))
                .thenReturn(List.of(post2, post1, hiddenPost4));

        Photo photo1 = new Photo(tripId, ownerUser.getId(), 1L, "uploads/posts/sample-my-khe.jpg", "Hoàng hôn Mỹ Khê");
        photo1.setId(10L);
        when(photoRepository.findByPostIdInOrderByCreatedAtAscIdAsc(anyCollection()))
                .thenReturn(List.of(photo1));

        Comment comment1 = new Comment(1L, memberBinh.getId(), "Ảnh đẹp quá anh ơi!");
        comment1.setId(100L);
        comment1.setStatus(PostStatus.VISIBLE);
        comment1.setCreatedAt(LocalDateTime.now().minusDays(40).plusHours(1));

        Comment hiddenComment = new Comment(1L, memberDung.getId(), "Bình luận spam bị ẩn");
        hiddenComment.setId(101L);
        hiddenComment.setStatus(PostStatus.HIDDEN);

        when(commentRepository.findByPostIdInAndStatusOrderByCreatedAtAscIdAsc(anyCollection(), eq(PostStatus.VISIBLE)))
                .thenReturn(List.of(comment1, hiddenComment));

        when(userRepository.findAllById(anySet())).thenReturn(List.of(ownerUser, memberBinh, memberDung));

        FeedPageViewDto feed = groupPostService.getFeedPage(tripId, ownerUser.getEmail());

        assertThat(feed.getTripTitle()).isEqualTo("Đà Nẵng – Hội An 4 ngày");
        // Only VISIBLE posts 2 and 1 are returned (Post 4 HIDDEN is excluded); newest Post 2 is first
        assertThat(feed.getPosts()).hasSize(2);
        assertThat(feed.getPosts().get(0).getId()).isEqualTo(2L);
        assertThat(feed.getPosts().get(0).getContent()).isEqualTo("Cao lầu Hội An ngon nhất từng ăn!");
        assertThat(feed.getPosts().get(0).isCanManage()).isTrue(); // Owner can manage memberBinh's post

        assertThat(feed.getPosts().get(1).getId()).isEqualTo(1L);
        assertThat(feed.getPosts().get(1).getPhotos()).hasSize(1);
        assertThat(feed.getPosts().get(1).getPhotos().get(0).getUrl()).isEqualTo("/trips/1/posts/photos/10");
        // Only VISIBLE comment 100 is returned (hiddenComment 101 is excluded)
        assertThat(feed.getPosts().get(1).getComments()).hasSize(1);
        assertThat(feed.getPosts().get(1).getComments().get(0).getContent()).isEqualTo("Ảnh đẹp quá anh ơi!");
    }

    @Test
    @DisplayName("Rule 1 (Invalid): Outsider chi.le or LEFT member dung.pham rejected with MSG07 on viewFeed")
    void shouldRejectViewFeedWithMsg07WhenUserIsLeftOrNonMember() {
        Long tripId = 1L;
        when(userRepository.findByEmail(outsiderChi.getEmail())).thenReturn(Optional.of(outsiderChi));
        doThrow(new AccessDeniedException("Not a member"))
                .when(tripPermissionService).requireMember(tripId, outsiderChi.getId());

        assertThatThrownBy(() -> groupPostService.getFeedPage(tripId, outsiderChi.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        verify(postRepository, never()).findByTripIdAndStatusOrderByCreatedAtDescIdDesc(anyLong(), any());
    }

    @Test
    @DisplayName("Rule 1 (Invalid): LEFT member dung.pham on Trip 3 rejected with MSG07 when attempting to create post")
    void shouldRejectCreatePostWithMsg07WhenUserIsLeftMember() {
        Long tripId = 3L;
        when(userRepository.findByEmail(memberDung.getEmail())).thenReturn(Optional.of(memberDung));
        doThrow(new AccessDeniedException("User LEFT trip 3"))
                .when(tripPermissionService).requireMember(tripId, memberDung.getId());

        CreatePostForm form = new CreatePostForm("Cố đăng bài khi đã rời nhóm");

        assertThatThrownBy(() -> groupPostService.createPost(tripId, memberDung.getEmail(), form, null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        verify(postRepository, never()).save(any());
    }

    // =========================================================================
    // RULE 3: Create Post (UC082 — text, photo-only, validation MSG02 & MSG04)
    // =========================================================================

    @Test
    @DisplayName("Rule 3 (Valid): Active member creates post with text and valid JPG/PNG photos")
    void shouldCreatePostWithTextAndValidJpgAndPngPhotosSuccessfully() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile jpgPhoto = new MockMultipartFile(
                "photos", "beach.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MockMultipartFile pngPhoto = new MockMultipartFile(
                "photos", "map.png", "image/png", VALID_PNG_BYTES);

        when(postRepository.save(any(Post.class))).thenAnswer(inv -> {
            Post p = inv.getArgument(0);
            p.setId(50L);
            p.setCreatedAt(LocalDateTime.now());
            return p;
        });

        when(fileStorageService.store(eq(jpgPhoto), eq("trips/1/posts"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/1/posts/uuid-1.jpg", "beach.jpg", "image/jpeg", VALID_JPEG_BYTES.length));
        when(fileStorageService.store(eq(pngPhoto), eq("trips/1/posts"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/1/posts/uuid-2.png", "map.png", "image/png", VALID_PNG_BYTES.length));

        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> {
            Photo ph = inv.getArgument(0);
            ph.setId(ph.getFilePath().endsWith(".jpg") ? 501L : 502L);
            return ph;
        });

        CreatePostForm form = new CreatePostForm("Check-in biển Mỹ Khê sáng sớm!");
        PostViewDto created = groupPostService.createPost(tripId, memberBinh.getEmail(), form, List.of(jpgPhoto, pngPhoto));

        assertThat(created.getId()).isEqualTo(50L);
        assertThat(created.getContent()).isEqualTo("Check-in biển Mỹ Khê sáng sớm!");
        assertThat(created.getPhotos()).hasSize(2);
        assertThat(created.getPhotos().get(0).getUrl()).isEqualTo("/trips/1/posts/photos/501");
        assertThat(created.getPhotos().get(1).getUrl()).isEqualTo("/trips/1/posts/photos/502");

        ArgumentCaptor<Photo> photoCaptor = ArgumentCaptor.forClass(Photo.class);
        verify(photoRepository, org.mockito.Mockito.times(2)).save(photoCaptor.capture());
        assertThat(photoCaptor.getAllValues()).allSatisfy(p -> {
            assertThat(p.getTripId()).isEqualTo(tripId);
            assertThat(p.getPostId()).isEqualTo(50L);
            assertThat(p.getUploadedBy()).isEqualTo(memberBinh.getId());
        });
    }

    @Test
    @DisplayName("Rule 3 (Valid): Photo-only post saves empty string content ('') and attaches photo row")
    void shouldCreatePhotoOnlyPostAndStoreEmptyStringContent() {
        Long tripId = 1L;
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());

        MockMultipartFile jpgPhoto = new MockMultipartFile(
                "photos", "sunset.jpg", "image/jpeg", VALID_JPEG_BYTES);

        when(postRepository.save(any(Post.class))).thenAnswer(inv -> {
            Post p = inv.getArgument(0);
            p.setId(51L);
            return p;
        });
        when(fileStorageService.store(eq(jpgPhoto), eq("trips/1/posts"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/1/posts/uuid-sunset.jpg", "sunset.jpg", "image/jpeg", VALID_JPEG_BYTES.length));
        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> {
            Photo ph = inv.getArgument(0);
            ph.setId(503L);
            return ph;
        });

        PostViewDto result = groupPostService.createPost(tripId, ownerUser.getEmail(), new CreatePostForm("   "), List.of(jpgPhoto));

        ArgumentCaptor<Post> postCaptor = ArgumentCaptor.forClass(Post.class);
        verify(postRepository).save(postCaptor.capture());
        assertThat(postCaptor.getValue().getContent()).isEmpty();
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getPhotos()).hasSize(1);
    }

    @Test
    @DisplayName("Rule 3 (Invalid): Rejects empty post (no text and no photo) with MSG02")
    void shouldRejectCreatePostWithMsg02WhenContentAndPhotosAreBothEmpty() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile unselectedSlot = new MockMultipartFile("photos", "", "application/octet-stream", new byte[0]);

        assertThatThrownBy(() -> groupPostService.createPost(
                tripId, memberBinh.getEmail(), new CreatePostForm("   "), List.of(unselectedSlot)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Trường này là bắt buộc");

        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 3 (Invalid): Rejects photo with invalid extension or Content-Type (e.g. GIF/WEBP/EXE) with MSG04")
    void shouldRejectCreatePostWithMsg04WhenPhotoHasInvalidExtensionOrContentType() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile gifFile = new MockMultipartFile(
                "photos", "anim.gif", "image/gif", new byte[]{0x47, 0x49, 0x46, 0x38, 0x39, 0x61});

        assertThatThrownBy(() -> groupPostService.createPost(
                tripId, memberBinh.getEmail(), new CreatePostForm("Ảnh GIF"), List.of(gifFile)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tệp ảnh không hợp lệ");

        verify(postRepository, never()).save(any());
        verify(fileStorageService, never()).store(any(), anyString(), any());
    }

    @Test
    @DisplayName("Rule 3 (Invalid): Rejects disguised file whose magic bytes do not match JPG/PNG with MSG04")
    void shouldRejectCreatePostWithMsg04WhenPhotoMagicBytesDoNotMatchJpgOrPng() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile fakeJpg = new MockMultipartFile(
                "photos", "fake.jpg", "image/jpeg", "This is plain text not JPEG".getBytes());

        assertThatThrownBy(() -> groupPostService.createPost(
                tripId, memberBinh.getEmail(), new CreatePostForm("Ảnh giả"), List.of(fakeJpg)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tệp ảnh không hợp lệ");

        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 3 (Invalid): Rejects photo larger than 5 MB with MSG04")
    void shouldRejectCreatePostWithMsg04WhenPhotoExceeds5Mb() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        byte[] oversizedBytes = new byte[(int) (GroupPostServiceImpl.MAX_PHOTO_BYTES + 10)];
        oversizedBytes[0] = (byte) 0xFF;
        oversizedBytes[1] = (byte) 0xD8;
        oversizedBytes[2] = (byte) 0xFF;

        MockMultipartFile oversizedJpg = new MockMultipartFile(
                "photos", "huge.jpg", "image/jpeg", oversizedBytes);

        assertThatThrownBy(() -> groupPostService.createPost(
                tripId, memberBinh.getEmail(), new CreatePostForm("Ảnh quá nặng"), List.of(oversizedJpg)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tệp ảnh không hợp lệ");

        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 3 (Invalid): Rejects post when more than 10 photos are uploaded")
    void shouldRejectCreatePostWhenMoreThanTenPhotosUploaded() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        List<MultipartFile> elevenPhotos = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            elevenPhotos.add(new MockMultipartFile("photos", "p" + i + ".jpg", "image/jpeg", VALID_JPEG_BYTES));
        }

        assertThatThrownBy(() -> groupPostService.createPost(
                tripId, memberBinh.getEmail(), new CreatePostForm("11 ảnh"), elevenPhotos))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("tối đa 10 ảnh");

        verify(postRepository, never()).save(any());
    }

    // =========================================================================
    // RULE 4: Edit Post (UC083 — author, trip owner, other member MSG07, empty MSG02)
    // =========================================================================

    @Test
    @DisplayName("Rule 4 (Valid): Author binh.tran edits own post #2 successfully")
    void shouldAllowPostAuthorToEditOwnPostContent() {
        Long tripId = 1L;
        Long postId = 2L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post2 = new Post(tripId, memberBinh.getId(), "Cao lầu Hội An ngon nhất từng ăn!");
        post2.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post2));
        when(postRepository.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));

        PostViewDto updated = groupPostService.editPost(
                tripId, postId, memberBinh.getEmail(), new EditPostForm("Cao lầu Hội An và mì Quảng đều ngon!"));

        assertThat(updated.getContent()).isEqualTo("Cao lầu Hội An và mì Quảng đều ngon!");
        verify(postRepository).save(post2);
    }

    @Test
    @DisplayName("Rule 4 (Valid): Trip owner an.nguyen edits member binh.tran's post #2 successfully")
    void shouldAllowTripOwnerToEditAnotherMembersPostContent() {
        Long tripId = 1L;
        Long postId = 2L;
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());
        when(tripPermissionService.isOwner(tripId, ownerUser.getId())).thenReturn(true);

        Post post2 = new Post(tripId, memberBinh.getId(), "Cao lầu Hội An ngon nhất từng ăn!");
        post2.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post2));
        when(postRepository.save(any(Post.class))).thenAnswer(inv -> inv.getArgument(0));

        PostViewDto updated = groupPostService.editPost(
                tripId, postId, ownerUser.getEmail(), new EditPostForm("Nội dung đã được chủ chuyến cập nhật"));

        assertThat(updated.getContent()).isEqualTo("Nội dung đã được chủ chuyến cập nhật");
        verify(postRepository).save(post2);
    }

    @Test
    @DisplayName("Rule 4 (Invalid): Member binh.tran attempting to edit owner an.nguyen's post #1 is rejected with MSG07")
    void shouldRejectEditPostWithMsg07WhenUserIsNeitherAuthorNorTripOwner() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());
        when(tripPermissionService.isOwner(tripId, memberBinh.getId())).thenReturn(false);

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê đẹp không tả nổi");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        assertThatThrownBy(() -> groupPostService.editPost(
                tripId, postId, memberBinh.getEmail(), new EditPostForm("Sửa trái phép bài của chủ chuyến")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 4 (Invalid): Editing a post to more than 5,000 characters is refused, not a server error (DEF-76)")
    void shouldRejectEditPostLongerThanTheLimit() {
        Long tripId = 1L;
        Long postId = 2L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post2 = new Post(tripId, memberBinh.getId(), "Cao lầu Hội An ngon nhất từng ăn!");
        post2.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post2));

        assertThatThrownBy(() -> groupPostService.editPost(
                tripId, postId, memberBinh.getEmail(), new EditPostForm("ả".repeat(5001))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5.000");

        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 4 (Invalid): Editing post with blank content is rejected with MSG02")
    void shouldRejectEditPostWithMsg02WhenEditedContentIsBlank() {
        Long tripId = 1L;
        Long postId = 2L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post2 = new Post(tripId, memberBinh.getId(), "Nội dung cũ");
        post2.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post2));

        assertThatThrownBy(() -> groupPostService.editPost(
                tripId, postId, memberBinh.getEmail(), new EditPostForm("   ")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Trường này là bắt buộc");

        verify(postRepository, never()).save(any());
    }

    // =========================================================================
    // RULE 5: Delete Post (UC084 — author, trip owner, other member MSG07, physical file cleanup)
    // =========================================================================

    @Test
    @DisplayName("Rule 5 (Valid): Author or Trip Owner deletes post along with comments, photo rows, and physical files")
    void shouldAllowAuthorToDeletePostAndCascadeCommentsPhotosAndPhysicalFiles() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        Photo attached = new Photo(tripId, ownerUser.getId(), postId, "trips/1/posts/uuid-my-khe.jpg", null);
        attached.setId(10L);
        when(photoRepository.findByPostIdOrderByCreatedAtAscIdAsc(postId)).thenReturn(List.of(attached));

        groupPostService.deletePost(tripId, postId, ownerUser.getEmail());

        verify(fileStorageService).delete("trips/1/posts/uuid-my-khe.jpg");
        verify(commentRepository).deleteByPostId(postId);
        verify(photoRepository).deleteByPostId(postId);
        verify(postRepository).delete(post1);
    }

    @Test
    @DisplayName("Rule 5 (Invalid): Member binh.tran attempting to delete owner an.nguyen's post #1 is rejected with MSG07")
    void shouldRejectDeletePostWithMsg07WhenUserIsOtherMember() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());
        when(tripPermissionService.isOwner(tripId, memberBinh.getId())).thenReturn(false);

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        assertThatThrownBy(() -> groupPostService.deletePost(tripId, postId, memberBinh.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        verify(postRepository, never()).delete(any());
        verify(fileStorageService, never()).delete(anyString());
    }

    // =========================================================================
    // RULE 6: Comments (UC085–UC087 — add, validate MSG02/MSG03, edit/delete permissions MSG07)
    // =========================================================================

    @Test
    @DisplayName("Rule 6 (Valid): Active member adds valid comment up to 1,000 characters")
    void shouldAddCommentSuccessfullyWhenValid() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(memberDung.getEmail())).thenReturn(Optional.of(memberDung));
        doNothing().when(tripPermissionService).requireMember(tripId, memberDung.getId());

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> {
            Comment c = inv.getArgument(0);
            c.setId(300L);
            c.setCreatedAt(LocalDateTime.now());
            return c;
        });

        CommentViewDto dto = groupPostService.addComment(
                tripId, postId, memberDung.getEmail(), new CommentForm("Lần sau đi tiếp nhé!"));

        assertThat(dto.getId()).isEqualTo(300L);
        assertThat(dto.getContent()).isEqualTo("Lần sau đi tiếp nhé!");
        assertThat(dto.getAuthorName()).isEqualTo("Dũng Phạm");
    }

    @Test
    @DisplayName("Rule 6 (Invalid): Rejects empty comment with MSG02")
    void shouldRejectAddCommentWithMsg02WhenContentIsBlank() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        assertThatThrownBy(() -> groupPostService.addComment(
                tripId, postId, memberBinh.getEmail(), new CommentForm("   ")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Trường này là bắt buộc");

        verify(commentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 6 (Invalid): Rejects comment exceeding 1,000 characters with MSG03")
    void shouldRejectAddCommentWithMsg03WhenContentExceeds1000Characters() {
        Long tripId = 1L;
        Long postId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        String over1000 = "c".repeat(1001);

        assertThatThrownBy(() -> groupPostService.addComment(
                tripId, postId, memberBinh.getEmail(), new CommentForm(over1000)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("1.000 ký tự");

        verify(commentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Rule 6 (Valid & Invalid): Comment edit and delete allowed for author/owner, rejected with MSG07 for other member")
    void shouldEnforceAuthorOrOwnerPermissionOnEditAndDeleteComment() {
        Long tripId = 1L;
        Long postId = 1L;
        Long commentId = 10L;

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn ở Mỹ Khê");
        post1.setId(postId);
        when(postRepository.findByIdAndTripId(postId, tripId)).thenReturn(Optional.of(post1));

        Comment commentByBinh = new Comment(postId, memberBinh.getId(), "Ảnh đẹp quá anh ơi!");
        commentByBinh.setId(commentId);
        when(commentRepository.findByIdAndPostId(commentId, postId)).thenReturn(Optional.of(commentByBinh));

        // 1. Other member (memberDung) tries to edit memberBinh's comment -> MSG07
        when(userRepository.findByEmail(memberDung.getEmail())).thenReturn(Optional.of(memberDung));
        doNothing().when(tripPermissionService).requireMember(tripId, memberDung.getId());
        when(tripPermissionService.isOwner(tripId, memberDung.getId())).thenReturn(false);

        assertThatThrownBy(() -> groupPostService.editComment(
                tripId, postId, commentId, memberDung.getEmail(), new CommentForm("Sửa bình luận người khác")))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        assertThatThrownBy(() -> groupPostService.deleteComment(
                tripId, postId, commentId, memberDung.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        // 2. Author (memberBinh) edits own comment -> succeeds
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());
        when(commentRepository.save(any(Comment.class))).thenAnswer(inv -> inv.getArgument(0));

        CommentViewDto edited = groupPostService.editComment(
                tripId, postId, commentId, memberBinh.getEmail(), new CommentForm("Ảnh chụp lúc mấy giờ vậy anh?"));
        assertThat(edited.getContent()).isEqualTo("Ảnh chụp lúc mấy giờ vậy anh?");

        // 3. Trip Owner (ownerUser) deletes memberBinh's comment -> succeeds
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());
        when(tripPermissionService.isOwner(tripId, ownerUser.getId())).thenReturn(true);

        groupPostService.deleteComment(tripId, postId, commentId, ownerUser.getEmail());
        verify(commentRepository).delete(commentByBinh);
    }

    @Test
    @DisplayName("Rule 1 & 3 (Valid & Invalid): Serving post photo requires ACTIVE trip membership")
    void shouldLoadPostPhotoForActiveMemberAndRejectNonMemberWithMsg07() {
        Long tripId = 1L;
        Long photoId = 10L;

        // Active member succeeds
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Post post1 = new Post(tripId, ownerUser.getId(), "Hoàng hôn Mỹ Khê");
        post1.setId(1L);
        when(postRepository.findByIdAndTripId(1L, tripId)).thenReturn(Optional.of(post1));

        Photo photo = new Photo(tripId, ownerUser.getId(), 1L, "uploads/posts/sample-my-khe.jpg", "Mỹ Khê");
        photo.setId(photoId);
        when(photoRepository.findByIdAndTripId(photoId, tripId)).thenReturn(Optional.of(photo));

        ByteArrayResource expected = new ByteArrayResource(VALID_JPEG_BYTES);
        when(fileStorageService.load("posts/sample-my-khe.jpg")).thenReturn(expected);

        Resource loaded = groupPostService.loadPostPhoto(tripId, photoId, memberBinh.getEmail());
        assertThat(loaded).isSameAs(expected);

        // Non-member chi.le rejected with MSG07
        when(userRepository.findByEmail(outsiderChi.getEmail())).thenReturn(Optional.of(outsiderChi));
        doThrow(new AccessDeniedException("Outsider"))
                .when(tripPermissionService).requireMember(tripId, outsiderChi.getId());

        assertThatThrownBy(() -> groupPostService.loadPostPhoto(tripId, photoId, outsiderChi.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");
    }

    // =========================================================================
    // TASK 3.7: GROUP ALBUM (UC088–UC090, GBR-02, DR-18)
    // =========================================================================

    @Test
    @DisplayName("Task 3.7 Rule 1 & 2 (Valid): Active member views all trip photos (post-attached & standalone) newest first with uploader name and timestamp")
    void shouldReturnAllTripPhotosNewestFirstWithUploaderAndTimestampInAlbum() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());
        when(tripPermissionService.isOwner(tripId, memberBinh.getId())).thenReturn(false);

        Trip trip = new Trip();
        trip.setId(tripId);
        trip.setOwnerId(ownerUser.getId());
        trip.setTitle("Đà Nẵng – Hội An 4 ngày");
        trip.setDestination("Đà Nẵng");
        trip.setPartySize((byte) 4);
        trip.setStatus(TripStatus.COMPLETED);
        when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));

        TripMember tmOwner = new TripMember(tripId, ownerUser.getId(), TripRole.OWNER);
        TripMember tmBinh = new TripMember(tripId, memberBinh.getId(), TripRole.MEMBER);
        when(entityManager.createQuery(anyString(), eq(TripMember.class))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("tripId"), eq(tripId))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("status"), eq(MemberStatus.ACTIVE))).thenReturn(memberQuery);
        when(memberQuery.getResultList()).thenReturn(List.of(tmOwner, tmBinh));

        // Photo 3 (newest, standalone post_id = null, uploaded by binh.tran)
        Photo photo3 = new Photo(tripId, memberBinh.getId(), null, "uploads/posts/sample-hoi-an.jpg", "Phố cổ về đêm");
        photo3.setId(3L);
        photo3.setCreatedAt(LocalDateTime.of(2026, 10, 5, 20, 30));

        // Photo 1 (older, attached to post 1, uploaded by owner an.nguyen)
        Photo photo1 = new Photo(tripId, ownerUser.getId(), 1L, "uploads/posts/sample-my-khe.jpg", "Hoàng hôn Mỹ Khê");
        photo1.setId(1L);
        photo1.setCreatedAt(LocalDateTime.of(2026, 10, 1, 18, 0));

        when(photoRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId)).thenReturn(List.of(photo3, photo1));
        when(userRepository.findAllById(anySet())).thenReturn(List.of(ownerUser, memberBinh));

        AlbumPageViewDto album = groupPostService.getAlbumPage(tripId, memberBinh.getEmail());

        assertThat(album.getPhotos()).hasSize(2);
        // Newest photo (photo 3 by Bình Trần) is first; memberBinh can delete own photo
        assertThat(album.getPhotos().get(0).getId()).isEqualTo(3L);
        assertThat(album.getPhotos().get(0).getUploaderName()).isEqualTo("Bình Trần");
        assertThat(album.getPhotos().get(0).getFormattedTime()).isEqualTo("20:30 · 05/10/2026");
        assertThat(album.getPhotos().get(0).getUrl()).isEqualTo("/trips/1/album/photos/3/file");
        assertThat(album.getPhotos().get(0).isCanDelete()).isTrue();

        // Older photo (photo 1 by An Nguyễn); memberBinh cannot delete owner's photo
        assertThat(album.getPhotos().get(1).getId()).isEqualTo(1L);
        assertThat(album.getPhotos().get(1).getPostId()).isEqualTo(1L);
        assertThat(album.getPhotos().get(1).getUploaderName()).isEqualTo("An Nguyễn");
        assertThat(album.getPhotos().get(1).getFormattedTime()).isEqualTo("18:00 · 01/10/2026");
        assertThat(album.getPhotos().get(1).isCanDelete()).isFalse();
    }

    @Test
    @DisplayName("Task 3.7 Rule 1 (Invalid): Outsider chi.le and LEFT member dung.pham rejected with MSG07 on viewAlbum and loadAlbumPhoto")
    void shouldRejectViewAlbumAndLoadAlbumPhotoWithMsg07WhenUserIsLeftOrOutsider() {
        Long trip1 = 1L;
        when(userRepository.findByEmail(outsiderChi.getEmail())).thenReturn(Optional.of(outsiderChi));
        doThrow(new AccessDeniedException("Outsider"))
                .when(tripPermissionService).requireMember(trip1, outsiderChi.getId());

        assertThatThrownBy(() -> groupPostService.getAlbumPage(trip1, outsiderChi.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        assertThatThrownBy(() -> groupPostService.loadAlbumPhoto(trip1, 1L, outsiderChi.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        // LEFT member dung.pham on Trip 3
        Long trip3 = 3L;
        when(userRepository.findByEmail(memberDung.getEmail())).thenReturn(Optional.of(memberDung));
        doThrow(new AccessDeniedException("LEFT member"))
                .when(tripPermissionService).requireMember(trip3, memberDung.getId());

        assertThatThrownBy(() -> groupPostService.getAlbumPage(trip3, memberDung.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        MockMultipartFile jpg = new MockMultipartFile("photos", "ha-giang.jpg", "image/jpeg", VALID_JPEG_BYTES);
        assertThatThrownBy(() -> groupPostService.uploadAlbumPhotos(trip3, memberDung.getEmail(), List.of(jpg)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");
    }

    @Test
    @DisplayName("Task 3.7 Rule 3 (Valid): Active member uploads multiple valid JPG and PNG photos to album with post_id NULL")
    void shouldUploadMultipleValidJpgAndPngAlbumPhotosWithNullPostId() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile jpgPhoto = new MockMultipartFile("photos", "hoi-an-1.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MockMultipartFile pngPhoto = new MockMultipartFile("photos", "hoi-an-2.png", "image/png", VALID_PNG_BYTES);

        when(fileStorageService.store(eq(jpgPhoto), eq("trips/1/album"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/1/album/uuid-a1.jpg", "hoi-an-1.jpg", "image/jpeg", VALID_JPEG_BYTES.length));
        when(fileStorageService.store(eq(pngPhoto), eq("trips/1/album"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/1/album/uuid-a2.png", "hoi-an-2.png", "image/png", VALID_PNG_BYTES.length));

        when(photoRepository.save(any(Photo.class))).thenAnswer(inv -> {
            Photo ph = inv.getArgument(0);
            ph.setId(ph.getFilePath().endsWith(".jpg") ? 601L : 602L);
            ph.setCreatedAt(LocalDateTime.now());
            return ph;
        });

        List<PhotoViewDto> uploaded = groupPostService.uploadAlbumPhotos(
                tripId, memberBinh.getEmail(), List.of(jpgPhoto, pngPhoto));

        assertThat(uploaded).hasSize(2);
        assertThat(uploaded.get(0).getId()).isEqualTo(601L);
        assertThat(uploaded.get(0).getPostId()).isNull();
        assertThat(uploaded.get(0).getUploadedBy()).isEqualTo(memberBinh.getId());
        assertThat(uploaded.get(0).getUrl()).isEqualTo("/trips/1/album/photos/601/file");
        assertThat(uploaded.get(1).getId()).isEqualTo(602L);
        assertThat(uploaded.get(1).getPostId()).isNull();
    }

    @Test
    @DisplayName("Task 3.7 Rule 3 (Invalid): Rejects album upload with MSG02 when no file is selected")
    void shouldRejectAlbumUploadWithMsg02WhenNoFileSelected() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile emptyInput = new MockMultipartFile("photos", "", "application/octet-stream", new byte[0]);

        assertThatThrownBy(() -> groupPostService.uploadAlbumPhotos(tripId, memberBinh.getEmail(), List.of(emptyInput)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Trường này là bắt buộc");

        verify(fileStorageService, never()).store(any(), anyString(), any());
        verify(photoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Task 3.7 Rule 3 (Invalid): All-or-nothing batch validation rejects mixed valid JPG + invalid GIF/magic-bytes with MSG04 and saves nothing")
    void shouldRejectAlbumUploadWithMsg04AndSaveNothingWhenBatchMixesValidAndInvalidFiles() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        MockMultipartFile validJpg = new MockMultipartFile("photos", "valid.jpg", "image/jpeg", VALID_JPEG_BYTES);
        MockMultipartFile invalidGif = new MockMultipartFile(
                "photos", "invalid.gif", "image/gif", new byte[]{0x47, 0x49, 0x46, 0x38, 0x39, 0x61});

        assertThatThrownBy(() -> groupPostService.uploadAlbumPhotos(
                tripId, memberBinh.getEmail(), List.of(validJpg, invalidGif)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tệp ảnh không hợp lệ");

        // Neither the valid JPG nor the invalid GIF may be stored or saved
        verify(fileStorageService, never()).store(any(), anyString(), any());
        verify(photoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Task 3.7 Rule 3 (Invalid): Rejects album upload with MSG04 when a file exceeds 5 MB or batch exceeds 10 files")
    void shouldRejectAlbumUploadWithMsg04WhenFileExceeds5MbOrMoreThan10Files() {
        Long tripId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        byte[] over5Mb = new byte[(int) (GroupPostServiceImpl.MAX_PHOTO_BYTES + 32)];
        over5Mb[0] = (byte) 0xFF;
        over5Mb[1] = (byte) 0xD8;
        over5Mb[2] = (byte) 0xFF;
        MockMultipartFile hugeJpg = new MockMultipartFile("photos", "huge.jpg", "image/jpeg", over5Mb);

        assertThatThrownBy(() -> groupPostService.uploadAlbumPhotos(tripId, memberBinh.getEmail(), List.of(hugeJpg)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tệp ảnh không hợp lệ");

        List<MultipartFile> elevenPhotos = new ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            elevenPhotos.add(new MockMultipartFile("photos", "img" + i + ".jpg", "image/jpeg", VALID_JPEG_BYTES));
        }

        assertThatThrownBy(() -> groupPostService.uploadAlbumPhotos(tripId, memberBinh.getEmail(), elevenPhotos))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("tối đa 10 ảnh");

        verify(fileStorageService, never()).store(any(), anyString(), any());
        verify(photoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Task 3.7 Rule 4 (Valid): Uploader binh.tran deletes own album photo #3 and removes physical file")
    void shouldAllowUploaderToDeleteOwnAlbumPhotoAndRemovePhysicalFile() {
        Long tripId = 1L;
        Long photoId = 3L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());

        Photo photo3 = new Photo(tripId, memberBinh.getId(), null, "uploads/posts/sample-hoi-an.jpg", "Phố cổ về đêm");
        photo3.setId(photoId);
        when(photoRepository.findByIdAndTripId(photoId, tripId)).thenReturn(Optional.of(photo3));

        groupPostService.deleteAlbumPhoto(tripId, photoId, memberBinh.getEmail());

        verify(fileStorageService).delete("posts/sample-hoi-an.jpg");
        verify(photoRepository).delete(photo3);
    }

    @Test
    @DisplayName("Task 3.7 Rule 4 (Valid): Trip owner an.nguyen deletes another member's photo or post-attached photo while keeping the post intact")
    void shouldAllowTripOwnerToDeleteAnotherMembersPhotoWhileKeepingAttachedPostIntact() {
        Long tripId = 1L;
        Long photoId = 3L;
        when(userRepository.findByEmail(ownerUser.getEmail())).thenReturn(Optional.of(ownerUser));
        doNothing().when(tripPermissionService).requireMember(tripId, ownerUser.getId());
        when(tripPermissionService.isOwner(tripId, ownerUser.getId())).thenReturn(true);

        // Photo uploaded by memberBinh and attached to post #2
        Photo photoAttachedToPost = new Photo(tripId, memberBinh.getId(), 2L, "trips/1/posts/uuid-post2.jpg", "Cao lầu");
        photoAttachedToPost.setId(photoId);
        when(photoRepository.findByIdAndTripId(photoId, tripId)).thenReturn(Optional.of(photoAttachedToPost));

        groupPostService.deleteAlbumPhoto(tripId, photoId, ownerUser.getEmail());

        verify(fileStorageService).delete("trips/1/posts/uuid-post2.jpg");
        verify(photoRepository).delete(photoAttachedToPost);
        // Post itself must remain intact (never deleted)
        verify(postRepository, never()).delete(any());
        verify(postRepository, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("Task 3.7 Rule 4 (Invalid): Member binh.tran attempting to delete owner an.nguyen's photo #1 is rejected with MSG07")
    void shouldRejectDeleteAlbumPhotoWithMsg07WhenUserIsNeitherUploaderNorTripOwner() {
        Long tripId = 1L;
        Long photoId = 1L;
        when(userRepository.findByEmail(memberBinh.getEmail())).thenReturn(Optional.of(memberBinh));
        doNothing().when(tripPermissionService).requireMember(tripId, memberBinh.getId());
        when(tripPermissionService.isOwner(tripId, memberBinh.getId())).thenReturn(false);

        Photo photo1ByAn = new Photo(tripId, ownerUser.getId(), 1L, "uploads/posts/sample-my-khe.jpg", "Hoàng hôn Mỹ Khê");
        photo1ByAn.setId(photoId);
        when(photoRepository.findByIdAndTripId(photoId, tripId)).thenReturn(Optional.of(photo1ByAn));

        assertThatThrownBy(() -> groupPostService.deleteAlbumPhoto(tripId, photoId, memberBinh.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        verify(fileStorageService, never()).delete(anyString());
        verify(photoRepository, never()).delete(any());
    }
}

