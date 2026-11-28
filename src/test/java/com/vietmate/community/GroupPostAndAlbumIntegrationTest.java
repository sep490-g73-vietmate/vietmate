package com.vietmate.community;

import com.vietmate.common.storage.FileStorageService;
import com.vietmate.community.entity.Comment;
import com.vietmate.community.entity.Photo;
import com.vietmate.community.entity.Post;
import com.vietmate.community.entity.PostStatus;
import com.vietmate.community.repository.CommentRepository;
import com.vietmate.community.repository.PhotoRepository;
import com.vietmate.community.repository.PostRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * End-to-end Integration Tests for Task 3.6 (Group Posts & Comments, UC081–UC087)
 * and Task 3.7 (Group Album, UC088–UC090) on SCR-25 Travel Group Space.
 * Owner: Long.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroupPostAndAlbumIntegrationTest {

    private static final byte[] VALID_1X1_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private PhotoRepository photoRepository;

    @Autowired
    private FileStorageService fileStorageService;

    private final List<String> storedFilesToClean = new ArrayList<>();

    @AfterEach
    void cleanUpStoredTestFiles() {
        for (String relPath : storedFilesToClean) {
            if (StringUtils.hasText(relPath)) {
                fileStorageService.delete(relPath);
            }
        }
        storedFilesToClean.clear();
    }

    @Test
    @DisplayName("IT-14 (Task 3.6 & 3.7 – UC081, UC082, UC085, UC086, UC088): Thành viên ACTIVE xem bài VISIBLE (ẩn bài HIDDEN), đăng bài kèm ảnh PNG, thêm/sửa bình luận và đồng bộ sang Album")
    void shouldCreatePostWithPhotoAddEditCommentAndVerifyVisibleFeedAndAlbumEndToEnd() throws Exception {
        Long tripId = 1L; // Đà Nẵng – Hội An 4 ngày

        // 1. View group posts feed: shows visible posts #2 & #1, hides HIDDEN post #4 ("Bán tour giá rẻ, inbox ngay!!!")
        mockMvc.perform(get("/trips/{tripId}/posts", tripId)
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("community/feed"))
                .andExpect(content().string(containsString("Cao lầu Hội An ngon nhất từng ăn!")))
                .andExpect(content().string(containsString("Hoàng hôn ở Mỹ Khê đẹp không tả nổi")))
                .andExpect(content().string(not(containsString("Bán tour giá rẻ, inbox ngay!!!"))));

        // 2. Create a new post with text and a valid PNG photo
        MockMultipartFile pngPhoto = new MockMultipartFile(
                "photos", "hoi-an-lantern.png", "image/png", VALID_1X1_PNG
        );

        mockMvc.perform(multipart("/trips/{tripId}/posts", tripId)
                        .file(pngPhoto)
                        .param("content", "Đèn lồng phố cổ Hội An lung linh quá!")
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/posts"))
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        List<Post> visiblePosts = postRepository.findByTripIdAndStatusOrderByCreatedAtDescIdDesc(tripId, PostStatus.VISIBLE);
        Post createdPost = visiblePosts.get(0);
        assertThat(createdPost.getContent()).isEqualTo("Đèn lồng phố cổ Hội An lung linh quá!");

        List<Photo> postPhotos = photoRepository.findByPostIdOrderByCreatedAtAscIdAsc(createdPost.getId());
        assertThat(postPhotos).hasSize(1);
        Photo createdPhoto = postPhotos.get(0);
        storedFilesToClean.add(createdPhoto.getFilePath());

        // 3. Add a comment and then edit it (UC085, UC086)
        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/comments", tripId, createdPost.getId())
                        .param("content", "Đẹp xuất sắc luôn!")
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        List<Comment> comments = commentRepository.findByPostIdInAndStatusOrderByCreatedAtAscIdAsc(
                List.of(createdPost.getId()), PostStatus.VISIBLE);
        assertThat(comments).hasSize(1);
        Long commentId = comments.get(0).getId();

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/comments/{commentId}/edit",
                        tripId, createdPost.getId(), commentId)
                        .param("content", "Đẹp xuất sắc luôn, tối nay mình ghé chụp nhé!")
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        assertThat(commentRepository.findById(commentId).orElseThrow().getContent())
                .isEqualTo("Đẹp xuất sắc luôn, tối nay mình ghé chụp nhé!");

        // 4. Verify the post photo appears in the Trip Album (UC088) and streams securely
        mockMvc.perform(get("/trips/{tripId}/album", tripId)
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(view().name("community/album"))
                .andExpect(content().string(containsString("/trips/1/album/photos/" + createdPhoto.getId() + "/file")));

        mockMvc.perform(get("/trips/{tripId}/posts/photos/{photoId}", tripId, createdPhoto.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }

    @Test
    @DisplayName("IT-15 (Task 3.6 – UC083, UC084, UC087, GBR-02, DR-18): Kiểm tra phân quyền sửa/xóa bài & bình luận giữa tác giả, chủ chuyến, thành viên khác và người ngoài/LEFT (MSG07 403)")
    void shouldEnforceAuthorAndTripOwnerPermissionsOnPostAndCommentEditAndDeleteEndToEnd() throws Exception {
        Long tripId = 1L;

        // 1. Member binh.tran tries to edit or delete owner an.nguyen's post #1 -> 403 MSG07
        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/edit", tripId, 1L)
                        .param("content", "Sửa trái phép bài của chủ chuyến")
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/delete", tripId, 1L)
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        // 2. Outsider chi.le on Trip 1 and LEFT member dung.pham on Trip 3 -> 403 MSG07
        mockMvc.perform(get("/trips/{tripId}/posts", 1L)
                        .with(user("vietmate.contact+chi@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        mockMvc.perform(get("/trips/{tripId}/posts", 3L)
                        .with(user("vietmate.contact+dung@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        // 3. Trip Owner an.nguyen edits member binh.tran's post #2 and then deletes it -> MSG05 & MSG06
        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/edit", tripId, 2L)
                        .param("content", "Cao lầu Hội An ngon nhất từng ăn (đã xác nhận bởi chủ chuyến)!")
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("feedSuccess", "Đã lưu thành công."));

        assertThat(postRepository.findById(2L).orElseThrow().getContent())
                .isEqualTo("Cao lầu Hội An ngon nhất từng ăn (đã xác nhận bởi chủ chuyến)!");

        mockMvc.perform(post("/trips/{tripId}/posts/{postId}/delete", tripId, 2L)
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("feedSuccess", "Đã xóa thành công."));

        assertThat(postRepository.findById(2L)).isEmpty();
    }

    @Test
    @DisplayName("IT-16 (Task 3.7 – UC089, DR-18): Tải ảnh lên Album nhóm kiểm tra lô all-or-nothing (lẫn ảnh lỗi thì không lưu gì) và lưu ảnh hợp lệ với post_id NULL")
    void shouldUploadAlbumPhotosAndEnforceAllOrNothingValidationEndToEnd() throws Exception {
        Long tripId = 1L;
        long beforeCount = photoRepository.countByTripId(tripId);

        MockMultipartFile validPng1 = new MockMultipartFile(
                "photos", "album-1.png", "image/png", VALID_1X1_PNG
        );
        MockMultipartFile invalidGif = new MockMultipartFile(
                "photos", "bad.gif", "image/gif", new byte[]{0x47, 0x49, 0x46, 0x38, 0x39, 0x61}
        );

        // 1. Mixed batch (valid PNG + invalid GIF) -> rejected with MSG04 and saves NOTHING
        mockMvc.perform(multipart("/trips/{tripId}/album/photos", tripId)
                        .file(validPng1)
                        .file(invalidGif)
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumError",
                        "Tệp ảnh không hợp lệ (chỉ chấp nhận JPG hoặc PNG, tối đa 5 MB mỗi ảnh)."));

        assertThat(photoRepository.countByTripId(tripId)).isEqualTo(beforeCount);

        // 2. Valid batch (2 PNG photos) -> saves both with post_id = NULL and flashes MSG05
        MockMultipartFile validPng2 = new MockMultipartFile(
                "photos", "album-2.png", "image/png", VALID_1X1_PNG
        );

        mockMvc.perform(multipart("/trips/{tripId}/album/photos", tripId)
                        .file(validPng1)
                        .file(validPng2)
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumSuccess", "Đã lưu thành công."));

        List<Photo> afterPhotos = photoRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId);
        assertThat(afterPhotos).hasSize((int) beforeCount + 2);
        for (int i = 0; i < 2; i++) {
            Photo uploaded = afterPhotos.get(i);
            storedFilesToClean.add(uploaded.getFilePath());
            assertThat(uploaded.getPostId()).isNull();
            assertThat(uploaded.getUploadedBy()).isEqualTo(3L); // binh.tran
        }

        // 3. Stream newly uploaded album photo securely for active member vs outsider
        Long newestPhotoId = afterPhotos.get(0).getId();
        mockMvc.perform(get("/trips/{tripId}/album/photos/{photoId}/file", tripId, newestPhotoId)
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));

        mockMvc.perform(get("/trips/{tripId}/album/photos/{photoId}/file", tripId, newestPhotoId)
                        .with(user("vietmate.contact+chi@gmail.com").roles("TRAVELER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("IT-17 (Task 3.7 – UC090, GBR-02): Phân quyền xóa ảnh Album (người tải hoặc chủ chuyến) và xóa ảnh gắn bài viết nhưng bài viết vẫn còn nguyên")
    void shouldEnforceDeleteAlbumPhotoPermissionsAndKeepAttachedPostIntactEndToEnd() throws Exception {
        Long tripId = 1L;

        // 1. Upload a new post with an attached PNG photo so we don't touch seed disk files
        MockMultipartFile postPng = new MockMultipartFile(
                "photos", "attached-to-post.png", "image/png", VALID_1X1_PNG
        );
        mockMvc.perform(multipart("/trips/{tripId}/posts", tripId)
                        .file(postPng)
                        .param("content", "Bài viết có ảnh đính kèm để kiểm tra xóa ảnh từ Album")
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        Post createdPost = postRepository.findByTripIdAndStatusOrderByCreatedAtDescIdDesc(tripId, PostStatus.VISIBLE).get(0);
        Photo attachedPhoto = photoRepository.findByPostIdOrderByCreatedAtAscIdAsc(createdPost.getId()).get(0);
        storedFilesToClean.add(attachedPhoto.getFilePath());

        // 2. Member binh.tran tries to delete owner an.nguyen's photo -> 403 MSG07
        mockMvc.perform(post("/trips/{tripId}/album/photos/{photoId}/delete", tripId, attachedPhoto.getId())
                        .with(user("vietmate.contact+binh@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("Bạn không có quyền thực hiện thao tác này.")));

        assertThat(photoRepository.findById(attachedPhoto.getId())).isPresent();

        // 3. Owner an.nguyen deletes the photo from the Album -> photo is deleted (MSG06), but createdPost remains intact!
        mockMvc.perform(post("/trips/{tripId}/album/photos/{photoId}/delete", tripId, attachedPhoto.getId())
                        .with(user("vietmate.contact+an@gmail.com").roles("TRAVELER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trips/1/album"))
                .andExpect(flash().attribute("albumSuccess", "Đã xóa thành công."));

        assertThat(photoRepository.findById(attachedPhoto.getId())).isEmpty();
        assertThat(postRepository.findById(createdPost.getId())).isPresent();
        assertThat(postRepository.findById(createdPost.getId()).orElseThrow().getContent())
                .isEqualTo("Bài viết có ảnh đính kèm để kiểm tra xóa ảnh từ Album");
    }
}

