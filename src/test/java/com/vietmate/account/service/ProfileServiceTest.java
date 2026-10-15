package com.vietmate.account.service;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.entity.*;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private TravelProfileRepository travelProfileRepository;

    @Mock
    private CompanionReviewRepository companionReviewRepository;

    @InjectMocks
    private ProfileService profileService;

    @TempDir
    Path tempDir;

    private User testUser;
    private TravelProfile testProfile;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(profileService, "avatarUploadDir", tempDir.toString());

        testUser = new User();
        testUser.setId(1L);
        testUser.setEmail("traveler@vietmate.vn");
        testUser.setUsername("traveler1");
        testUser.setFullName("Nguyen Van A");
        testUser.setAvatarUrl("/images/default-avatar.png");
        testUser.setRole(UserRole.TRAVELER);
        testUser.setStatus(UserStatus.ACTIVE);
        testUser.setEmailVerified(true);

        testProfile = new TravelProfile(testUser);
        testProfile.setId(10L);
        testProfile.setAge((byte) 26);
        testProfile.setGender(Gender.MALE);
        testProfile.setBio("Yêu thích khám phá Việt Nam");
        testProfile.setTravelStyle(TravelStyle.BALANCED);
        testProfile.setBudgetLevel(BudgetLevel.MEDIUM);
        testProfile.setInterests("[\"BEACH\",\"MOUNTAIN\"]");
    }

    @Test
    @DisplayName("Lấy form hồ sơ thành công khi email tồn tại")
    void getProfileFormByEmail_Success() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = profileService.getProfileFormByEmail("traveler@vietmate.vn");

        assertThat(form).isNotNull();
        assertThat(form.getFullName()).isEqualTo("Nguyen Van A");
        assertThat(form.getAge()).isEqualTo((byte) 26);
        assertThat(form.getGender()).isEqualTo(Gender.MALE);
        assertThat(form.getTravelStyle()).isEqualTo(TravelStyle.BALANCED);
        assertThat(form.getBudgetLevel()).isEqualTo(BudgetLevel.MEDIUM);
        assertThat(form.getInterests()).containsExactly("BEACH", "MOUNTAIN");
    }

    @Test
    @DisplayName("Lấy form hồ sơ thất bại khi email không tồn tại")
    void getProfileFormByEmail_UserNotFound() {
        when(userRepository.findByEmail("unknown@vietmate.vn")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profileService.getProfileFormByEmail("unknown@vietmate.vn"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Không tìm thấy người dùng");
    }

    @Test
    @DisplayName("Cập nhật hồ sơ thành công không có avatar mới")
    void updateProfile_Success_WithoutAvatar() throws IOException {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van B");
        form.setAge((byte) 28);
        form.setGender(Gender.OTHER);
        form.setBio("Thông tin giới thiệu mới");
        form.setTravelStyle(TravelStyle.ADVENTUROUS);
        form.setBudgetLevel(BudgetLevel.HIGH);
        form.setInterests(List.of("FOOD", "CULTURE"));

        profileService.updateProfile("traveler@vietmate.vn", form);

        assertThat(testUser.getFullName()).isEqualTo("Nguyen Van B");
        assertThat(testProfile.getAge()).isEqualTo((byte) 28);
        assertThat(testProfile.getGender()).isEqualTo(Gender.OTHER);
        assertThat(testProfile.getBio()).isEqualTo("Thông tin giới thiệu mới");
        assertThat(testProfile.getTravelStyle()).isEqualTo(TravelStyle.ADVENTUROUS);
        assertThat(testProfile.getBudgetLevel()).isEqualTo(BudgetLevel.HIGH);
        assertThat(testProfile.getInterests()).contains("FOOD", "CULTURE");

        verify(userRepository).save(testUser);
        verify(travelProfileRepository).save(testProfile);
    }

    @Test
    @DisplayName("Cập nhật hồ sơ kèm upload avatar hợp lệ (<= 2MB, jpg/png/webp)")
    void updateProfile_WithValidAvatar_Success() throws IOException {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        MockMultipartFile avatar = new MockMultipartFile(
                "avatarFile",
                "my_photo.png",
                "image/png",
                "fake image content".getBytes()
        );

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setAvatarFile(avatar);

        profileService.updateProfile("traveler@vietmate.vn", form);

        assertThat(testUser.getAvatarUrl()).startsWith("/uploads/avatars/avatar_");
        assertThat(testUser.getAvatarUrl()).endsWith(".png");
        verify(userRepository).save(testUser);
    }

    @Test
    @DisplayName("Upload avatar thất bại khi file vượt quá 2MB")
    void updateProfile_OversizedAvatar_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));

        byte[] largeContent = new byte[3 * 1024 * 1024]; // 3MB
        MockMultipartFile largeAvatar = new MockMultipartFile(
                "avatarFile",
                "large.jpg",
                "image/jpeg",
                largeContent
        );

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setAvatarFile(largeAvatar);

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Dung lượng ảnh đại diện tối đa là 2MB");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Upload avatar thất bại khi định dạng không được phép (.pdf, .exe)")
    void updateProfile_InvalidExtension_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));

        MockMultipartFile invalidAvatar = new MockMultipartFile(
                "avatarFile",
                "document.pdf",
                "application/pdf",
                "pdf content".getBytes()
        );

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setAvatarFile(invalidAvatar);

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Chỉ chấp nhận các định dạng ảnh");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Xem hồ sơ công khai (UC08): Có đánh giá tính điểm trung bình chính xác")
    void getPublicProfile_WithReviews_CalculatesRating() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(companionReviewRepository.getAverageRatingForUser(1L)).thenReturn(4.66666);
        when(companionReviewRepository.countReviewsForUser(1L)).thenReturn(3L);

        PublicProfileDto dto = profileService.getPublicProfile(1L, "other@vietmate.vn");

        assertThat(dto).isNotNull();
        assertThat(dto.getFullName()).isEqualTo("Nguyen Van A");
        assertThat(dto.getAverageRating()).isEqualTo(4.7);
        assertThat(dto.getRatingFormatted()).isEqualTo("4.7");
        assertThat(dto.getReviewCount()).isEqualTo(3L);
        assertThat(dto.isOwnProfile()).isFalse();
    }

    @Test
    @DisplayName("Xem hồ sơ công khai (UC08): Chưa có đánh giá thì hiện 'Chưa có đánh giá' (BR-13)")
    void getPublicProfile_WithoutReviews_ShowsDefaultText() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(companionReviewRepository.getAverageRatingForUser(1L)).thenReturn(null);
        when(companionReviewRepository.countReviewsForUser(1L)).thenReturn(0L);

        PublicProfileDto dto = profileService.getPublicProfile(1L, "traveler@vietmate.vn");

        assertThat(dto).isNotNull();
        assertThat(dto.getAverageRating()).isNull();
        assertThat(dto.getRatingFormatted()).isEqualTo("Chưa có đánh giá");
        assertThat(dto.getReviewCount()).isEqualTo(0L);
        assertThat(dto.isOwnProfile()).isTrue();
    }

    @Test
    @DisplayName("Xem hồ sơ công khai thất bại khi userId không tồn tại")
    void getPublicProfile_UserNotFound_ThrowsException() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profileService.getPublicProfile(999L, null))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessageContaining("Không tìm thấy người dùng");
    }

    @Test
    @DisplayName("Chuyển đổi mảng JSON interests hai chiều chính xác")
    void interests_JsonSerializationAndDeserialization() {
        List<String> original = List.of("BEACH", "MOUNTAIN", "FOOD");
        String json = profileService.serializeInterestsJson(original);

        assertThat(json).isEqualTo("[\"BEACH\",\"MOUNTAIN\",\"FOOD\"]");

        List<String> parsed = profileService.parseInterestsJson(json);
        assertThat(parsed).containsExactlyElementsOf(original);
    }
}
