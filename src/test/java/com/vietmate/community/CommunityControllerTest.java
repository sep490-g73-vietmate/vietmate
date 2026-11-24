package com.vietmate.community;

import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.community.controller.CommunityController;
import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.CommentForm;
import com.vietmate.community.dto.CommentViewDto;
import com.vietmate.community.dto.CreatePostForm;
import com.vietmate.community.dto.EditPostForm;
import com.vietmate.community.dto.FeedPageViewDto;
import com.vietmate.community.dto.PhotoViewDto;
import com.vietmate.community.dto.PostViewDto;
import com.vietmate.community.service.GroupPostService;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(CommunityController.class)
@ImportAutoConfiguration({
        SecurityAutoConfiguration.class,
        ServletWebSecurityAutoConfiguration.class,
        SecurityFilterAutoConfiguration.class
})
class CommunityControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GroupPostService groupPostService;

    /** Trip header of the trip-space menu (itinerary/fragments/trip-nav); null = header not shown. */
    @MockitoBean(name = "tripSpace")
    private com.vietmate.itinerary.controller.TripSpace tripSpace;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private CurrentUserService currentUserService;

    @Test
    @DisplayName("GET /trips/{tripId}/posts: Renders SCR-25 feed with visible posts, photos, comments, and no non-spec buttons")
    void shouldRenderFeedPageForActiveMember() throws Exception {
        Long tripId = 1L;
        PhotoViewDto photo = new PhotoViewDto(1L, tripId, 1L, 2L, "/trips/1/posts/photos/1", "Hoàng hôn Mỹ Khê");
        CommentViewDto comment = new CommentViewDto(
                1L, 1L, 3L, "Bình Trần", null, "BT", "Thành viên", false,
                "Ảnh đẹp quá anh ơi!", LocalDateTime.now(), false);
        PostViewDto post = new PostViewDto(
                1L, tripId, 2L, "An Nguyễn", null, "AN", "Trưởng nhóm", true,
                "Hoàng hôn ở Mỹ Khê đẹp không tả nổi", LocalDateTime.now(), true,
                List.of(photo), List.of(comment));

        FeedPageViewDto feed = new FeedPageViewDto();
        feed.setTripId(tripId);
        feed.setTripTitle("Đà Nẵng – Hội An 4 ngày");
        feed.setDestination("Đà Nẵng");
        feed.setStatusLabel("Đã hoàn thành");
        feed.setCurrentUserName("An Nguyễn");
        feed.setCurrentUserEmail("an.nguyen@gmail.com");
        feed.setCurrentUserInitials("AN");
        feed.setCurrentUserRoleLabel("Trưởng nhóm");
        feed.setPosts(List.of(post));

        when(groupPostService.getFeedPage(eq(tripId), eq("an.nguyen@gmail.com"))).thenReturn(feed);

        mockMvc.perform(get("/trips/{tripId}/posts", tripId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("community/feed"))
                .andExpect(model().attributeExists("feed", "posts", "tripId"))
                .andExpect(content().string(containsString("Đà Nẵng – Hội An 4 ngày")))
                .andExpect(content().string(containsString("Hoàng hôn ở Mỹ Khê đẹp không tả nổi")))
                .andExpect(content().string(containsString("Ảnh đẹp quá anh ơi!")))
                .andExpect(content().string(containsString("/trips/1/posts/photos/1")))
                .andExpect(content().string(not(containsString("Bạn bè"))))
                .andExpect(content().string(not(containsString("lượt thích"))));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/posts: Returns 403 Forbidden with MSG07 when user is not an active member (chi.le / LEFT dung.pham)")
    void shouldReturn403WithMsg07WhenUserIsNotActiveMember() throws Exception {
        Long tripId = 1L;
        when(groupPostService.getFeedPage(eq(tripId), eq("chi.le@gmail.com")))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(get("/trips/{tripId}/posts", tripId)
                        .with(user("chi.le@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts: Rejects request without CSRF token with 403 Forbidden")
    void shouldRejectPostWithoutCsrfToken() throws Exception {
        mockMvc.perform(multipart("/trips/{tripId}/posts", 1L)
                        .param("content", "Bài viết thiếu CSRF")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts: Creates post with valid photo and redirects with MSG05")
    void shouldCreatePostAndRedirectWithSuccessMessage() throws Exception {
        Long tripId = 1L;
        MockMultipartFile photo = new MockMultipartFile(
                "photos", "my-khe.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

        when(groupPostService.createPost(eq(tripId), eq("an.nguyen@gmail.com"), any(CreatePostForm.class), anyList()))
                .thenReturn(new PostViewDto());

        mockMvc.perform(multipart("/trips/{tripId}/posts", tripId)
                        .file(photo)
                        .param("content", "Bài đăng mới")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts: Flashes MSG02/MSG04 error when post validation fails")
    void shouldFlashErrorWhenCreatePostValidationFails() throws Exception {
        Long tripId = 1L;
        when(groupPostService.createPost(eq(tripId), eq("an.nguyen@gmail.com"), any(CreatePostForm.class), any()))
                .thenThrow(new BusinessException("Trường này là bắt buộc. Vui lòng nhập nội dung hoặc đính kèm ít nhất một ảnh hợp lệ."));

        mockMvc.perform(multipart("/trips/{tripId}/posts", tripId)
                        .param("content", "   ")
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedError",
                        "Trường này là bắt buộc. Vui lòng nhập nội dung hoặc đính kèm ít nhất một ảnh hợp lệ."));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts/{postId}/edit: Returns 403 MSG07 when non-author member binh.tran edits post #1")
    void shouldReturn403WithMsg07WhenNonAuthorMemberEditsPost() throws Exception {
        Long tripId = 1L;
        Long postId = 1L;
        when(groupPostService.editPost(eq(tripId), eq(postId), eq("binh.tran@gmail.com"), any(EditPostForm.class)))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/edit", tripId, postId)
                        .param("content", "Sửa bài của người khác")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts/{postId}/delete: Deletes post and redirects with MSG06")
    void shouldDeletePostAndRedirectWithMsg06() throws Exception {
        Long tripId = 1L;
        Long postId = 1L;
        doNothing().when(groupPostService).deletePost(tripId, postId, "an.nguyen@gmail.com");

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/delete", tripId, postId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedSuccess", "Đã xóa thành công."));

        verify(groupPostService).deletePost(tripId, postId, "an.nguyen@gmail.com");
    }

    @Test
    @DisplayName("POST /trips/{tripId}/posts/{postId}/comments & /comments/{commentId}/edit|delete: Handles comment lifecycle and MSG03/MSG05/MSG06/MSG07")
    void shouldHandleAddEditAndDeleteCommentEndpoints() throws Exception {
        Long tripId = 1L;
        Long postId = 1L;
        Long commentId = 10L;

        when(groupPostService.addComment(eq(tripId), eq(postId), eq("binh.tran@gmail.com"), any(CommentForm.class)))
                .thenReturn(new CommentViewDto());

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/comments", tripId, postId)
                        .param("content", "Bình luận hợp lệ")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        // Edit comment via /trips/{tripId}/comments/{commentId}/edit
        when(groupPostService.editComment(eq(tripId), eq(null), eq(commentId), eq("binh.tran@gmail.com"), any(CommentForm.class)))
                .thenReturn(new CommentViewDto());

        mockMvc.perform(post("/trips/{tripId}/comments/{commentId}/edit", tripId, commentId)
                        .param("content", "Bình luận đã sửa")
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        // Delete comment by unauthorized member -> 403 MSG07
        doThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."))
                .when(groupPostService).deleteComment(tripId, postId, commentId, "dung.pham@gmail.com");

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/comments/{commentId}/delete", tripId, postId, commentId)
                        .with(user("dung.pham@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/posts/photos/{photoId}: Streams photo for active member and returns 403 for outsider")
    void shouldServePostPhotoSecurely() throws Exception {
        Long tripId = 1L;
        Long photoId = 1L;
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(groupPostService.loadPostPhoto(tripId, photoId, "an.nguyen@gmail.com"))
                .thenReturn(new ByteArrayResource(jpegBytes));

        mockMvc.perform(get("/trips/{tripId}/posts/photos/{photoId}", tripId, photoId)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.IMAGE_JPEG_VALUE))
                .andExpect(content().bytes(jpegBytes));

        when(groupPostService.loadPostPhoto(tripId, photoId, "chi.le@gmail.com"))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(get("/trips/{tripId}/posts/photos/{photoId}", tripId, photoId)
                        .with(user("chi.le@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    // =========================================================================
    // TASK 3.7: GROUP ALBUM ENDPOINTS (UC088–UC090)
    // =========================================================================

    @Test
    @DisplayName("GET /trips/{tripId}/album: Renders SCR-25 album tab with photos (uploader name, timestamp, MSG09 confirm) and empty state")
    void shouldRenderAlbumPageAndEmptyStateForActiveMember() throws Exception {
        Long tripId = 1L;
        PhotoViewDto photo3 = new PhotoViewDto(
                3L, tripId, null, 3L, "Bình Trần", null, "BT", "Thành viên", false,
                "/trips/1/album/photos/3/file", "Phố cổ về đêm",
                LocalDateTime.of(2026, 10, 5, 20, 30), true);
        PhotoViewDto photo1 = new PhotoViewDto(
                1L, tripId, 1L, 2L, "An Nguyễn", null, "AN", "Trưởng nhóm", true,
                "/trips/1/album/photos/1/file", "Hoàng hôn Mỹ Khê",
                LocalDateTime.of(2026, 10, 1, 18, 0), false);

        AlbumPageViewDto album = new AlbumPageViewDto();
        album.setTripId(tripId);
        album.setTripTitle("Đà Nẵng – Hội An 4 ngày");
        album.setDestination("Đà Nẵng");
        album.setStatusLabel("Đã hoàn thành");
        album.setCurrentUserName("Bình Trần");
        album.setCurrentUserEmail("binh.tran@gmail.com");
        album.setCurrentUserInitials("BT");
        album.setCurrentUserRoleLabel("Thành viên");
        album.setPhotos(List.of(photo3, photo1));

        when(groupPostService.getAlbumPage(eq(tripId), any(), eq("binh.tran@gmail.com"))).thenReturn(album);

        mockMvc.perform(get("/trips/{tripId}/album", tripId)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("community/album"))
                .andExpect(model().attributeExists("album", "photos", "tripId", "msg09Photo"))
                .andExpect(content().string(containsString("Kho ảnh kỷ niệm chuyến đi")))
                .andExpect(content().string(containsString("Bình Trần")))
                .andExpect(content().string(containsString("20:30 · 05/10/2026")))
                .andExpect(content().string(containsString("An Nguyễn")))
                .andExpect(content().string(containsString("18:00 · 01/10/2026")))
                .andExpect(content().string(containsString("/trips/1/album/photos/3/file")))
                .andExpect(content().string(containsString("Bạn có chắc chắn muốn xóa ảnh này không?")));

        // Empty album state on Trip 3
        AlbumPageViewDto emptyAlbum = new AlbumPageViewDto();
        emptyAlbum.setTripId(3L);
        emptyAlbum.setTripTitle("Phượt Hà Giang mùa lúa chín");
        emptyAlbum.setCurrentUserName("An Nguyễn");
        emptyAlbum.setCurrentUserEmail("an.nguyen@gmail.com");
        emptyAlbum.setPhotos(List.of());
        when(groupPostService.getAlbumPage(eq(3L), any(), eq("an.nguyen@gmail.com"))).thenReturn(emptyAlbum);

        mockMvc.perform(get("/trips/{tripId}/album", 3L)
                        .with(user("an.nguyen@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Chưa có ảnh nào trong album của chuyến đi này")));
    }

    @Test
    @DisplayName("GET & POST /trips/{tripId}/album: Returns 403 Forbidden with MSG07 when user is not an active member (chi.le / LEFT dung.pham)")
    void shouldReturn403WithMsg07OnAlbumEndpointsWhenUserIsNotActiveMember() throws Exception {
        Long tripId = 1L;
        when(groupPostService.getAlbumPage(eq(tripId), any(), eq("chi.le@gmail.com")))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(get("/trips/{tripId}/album", tripId)
                        .with(user("chi.le@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        when(groupPostService.uploadAlbumPhotos(eq(3L), any(), eq("dung.pham@gmail.com"), any()))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(multipart("/trips/{tripId}/album/photos", 3L)
                        .with(user("dung.pham@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/album/photos: Enforces CSRF, redirects with MSG05 on valid upload, and flashes MSG02/MSG04 on validation error")
    void shouldUploadAlbumPhotosAndRedirectWithMsg05OrFlashMsg02Msg04OnError() throws Exception {
        Long tripId = 1L;
        MockMultipartFile photo = new MockMultipartFile(
                "photos", "hoi-an.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

        // Missing CSRF -> 403
        mockMvc.perform(multipart("/trips/{tripId}/album/photos", tripId)
                        .file(photo)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());

        // Valid upload -> MSG05
        when(groupPostService.uploadAlbumPhotos(eq(tripId), any(), eq("binh.tran@gmail.com"), anyList()))
                .thenReturn(List.of(new PhotoViewDto()));

        mockMvc.perform(multipart("/trips/{tripId}/album/photos", tripId)
                        .file(photo)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumSuccess", "Đã lưu thành công."));

        // Invalid upload (.gif or > 5 MB) -> MSG04
        when(groupPostService.uploadAlbumPhotos(eq(tripId), any(), eq("binh.tran@gmail.com"), any()))
                .thenThrow(new BusinessException("Tệp ảnh không hợp lệ (chỉ chấp nhận JPG hoặc PNG, tối đa 5 MB mỗi ảnh)."));

        mockMvc.perform(multipart("/trips/{tripId}/album/photos", tripId)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumError",
                        "Tệp ảnh không hợp lệ (chỉ chấp nhận JPG hoặc PNG, tối đa 5 MB mỗi ảnh)."));
    }

    @Test
    @DisplayName("POST /trips/{tripId}/album/photos/{photoId}/delete: Deletes photo with MSG06 for uploader/owner and returns 403 MSG07 for other member")
    void shouldDeleteAlbumPhotoWithMsg06ForOwnerOrUploaderAndReturn403Msg07ForOtherMember() throws Exception {
        Long tripId = 1L;

        // binh.tran deletes own photo #3 -> MSG06
        doNothing().when(groupPostService).deleteAlbumPhoto(tripId, 3L, "binh.tran@gmail.com");

        mockMvc.perform(post("/trips/{tripId}/album/photos/{photoId}/delete", tripId, 3L)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumSuccess", "Đã xóa thành công."));

        verify(groupPostService).deleteAlbumPhoto(tripId, 3L, "binh.tran@gmail.com");

        // binh.tran attempts to delete an.nguyen's photo #1 -> 403 MSG07
        doThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."))
                .when(groupPostService).deleteAlbumPhoto(tripId, 1L, "binh.tran@gmail.com");

        mockMvc.perform(post("/trips/{tripId}/album/photos/{photoId}/delete", tripId, 1L)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));
    }

    @Test
    @DisplayName("GET /trips/{tripId}/album/photos/{photoId}/file: Streams album photo for active member and returns 403 for outsider")
    void shouldServeAlbumPhotoFileSecurelyForActiveMemberAndRejectOutsiderWith403() throws Exception {
        Long tripId = 1L;
        Long photoId = 3L;
        byte[] jpegBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(groupPostService.loadAlbumPhoto(tripId, photoId, "binh.tran@gmail.com"))
                .thenReturn(new ByteArrayResource(jpegBytes));

        mockMvc.perform(get("/trips/{tripId}/album/photos/{photoId}/file", tripId, photoId)
                        .with(user("binh.tran@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.IMAGE_JPEG_VALUE))
                .andExpect(content().bytes(jpegBytes));

        when(groupPostService.loadAlbumPhoto(tripId, photoId, "chi.le@gmail.com"))
                .thenThrow(new AccessDeniedException("Bạn không có quyền thực hiện thao tác này."));

        mockMvc.perform(get("/trips/{tripId}/album/photos/{photoId}/file", tripId, photoId)
                        .with(user("chi.le@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }
}

