package com.vietmate.account.service;

import com.vietmate.account.dto.ProfileUpdateForm;
import com.vietmate.account.dto.ProfileViewDto;
import com.vietmate.account.dto.PublicProfileDto;
import com.vietmate.account.entity.*;
import com.vietmate.account.repository.IdVerificationRepository;
import com.vietmate.account.repository.TravelProfileRepository;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.history.repository.CompanionReviewRepository;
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
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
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

    @Mock
    private IdVerificationRepository idVerificationRepository;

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
        testUser.setPhoneNumber("0912345678");
        testUser.setAvatarUrl("/images/default-avatar.png");
        testUser.setRole(UserRole.TRAVELER);
        testUser.setStatus(UserStatus.ACTIVE);
        testUser.setEmailVerified(true);
        testUser.setVerified(true);

        testProfile = new TravelProfile(testUser);
        testProfile.setId(10L);
        testProfile.setDateOfBirth(LocalDate.of(1998, 5, 20));
        testProfile.setAge((byte) 28);
        testProfile.setGender(Gender.MALE);
        testProfile.setBio("Yêu thích khám phá Việt Nam");
        testProfile.setSpecialNeeds("Không ăn được cay");
        testProfile.setTravelStyle(TravelStyle.BALANCED);
        testProfile.setBudgetLevel(BudgetLevel.MEDIUM);
        testProfile.setBudget(new BigDecimal("5000000"));
        testProfile.setInterests("[\"Biển\",\"Ẩm thực\"]");
    }

    @Test
    @DisplayName("Lấy dữ liệu hiển thị hồ sơ (ProfileViewDto) đầy đủ khi có review và KYC")
    void getProfileView_Success_WithReviewsAndKyc() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(companionReviewRepository.getAverageRatingForUser(1L)).thenReturn(4.82);
        when(companionReviewRepository.countReviewsForUser(1L)).thenReturn(10L);

        IdVerification kyc = new IdVerification();
        kyc.setStatus(VerificationStatus.APPROVED);
        when(idVerificationRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.of(kyc));

        ProfileViewDto view = profileService.getProfileView("traveler@vietmate.vn");

        assertThat(view).isNotNull();
        assertThat(view.getFullName()).isEqualTo("Nguyen Van A");
        assertThat(view.getPhoneNumber()).isEqualTo("0912345678");
        assertThat(view.isVerified()).isTrue();
        assertThat(view.getIdVerificationStatus()).isEqualTo(VerificationStatus.APPROVED);
        assertThat(view.getAverageRating()).isEqualTo(4.8);
        assertThat(view.getReviewCount()).isEqualTo(10L);
        assertThat(view.getInterests()).containsExactly("Biển", "Ẩm thực");
        assertThat(view.getBudget()).isEqualByComparingTo(new BigDecimal("5000000"));
    }

    @Test
    @DisplayName("Lấy dữ liệu hiển thị hồ sơ khi chưa có đánh giá nào")
    void getProfileView_Success_WithoutReviews() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));
        when(companionReviewRepository.getAverageRatingForUser(1L)).thenReturn(null);
        when(companionReviewRepository.countReviewsForUser(1L)).thenReturn(0L);
        when(idVerificationRepository.findFirstByUserIdOrderByCreatedAtDesc(1L)).thenReturn(Optional.empty());

        ProfileViewDto view = profileService.getProfileView("traveler@vietmate.vn");

        assertThat(view).isNotNull();
        assertThat(view.getAverageRating()).isNull();
        assertThat(view.getReviewCount()).isEqualTo(0L);
    }

    @Test
    @DisplayName("Lấy form hồ sơ thành công khi email tồn tại")
    void getProfileFormByEmail_Success() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = profileService.getProfileFormByEmail("traveler@vietmate.vn");

        assertThat(form).isNotNull();
        assertThat(form.getFullName()).isEqualTo("Nguyen Van A");
        assertThat(form.getPhoneNumber()).isEqualTo("0912345678");
        assertThat(form.getDateOfBirth()).isEqualTo(LocalDate.of(1998, 5, 20));
        assertThat(form.getSpecialNeeds()).isEqualTo("Không ăn được cay");
        assertThat(form.getBudget()).isEqualByComparingTo(new BigDecimal("5000000"));
        assertThat(form.getInterests()).containsExactly("Biển", "Ẩm thực");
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
    @DisplayName("Cập nhật hồ sơ thành công: chuẩn hóa số điện thoại +84 và tính lại tuổi từ ngày sinh")
    void updateProfile_Success_NormalizePhoneAndCalculateAge() throws IOException {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        LocalDate dob = LocalDate.now().minusYears(25);

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van B");
        form.setPhoneNumber("+84987654321"); // Format +84
        form.setDateOfBirth(dob);
        form.setGender(Gender.OTHER);
        form.setBio("Bio moi");
        form.setSpecialNeeds("An chay");
        form.setTravelStyle(TravelStyle.ADVENTUROUS);
        form.setBudgetLevel(BudgetLevel.HIGH);
        form.setBudget(new BigDecimal("8000000"));
        form.setInterests(List.of("Leo núi", "Cắm trại"));

        profileService.updateProfile("traveler@vietmate.vn", form);

        assertThat(testUser.getFullName()).isEqualTo("Nguyen Van B");
        assertThat(testUser.getPhoneNumber()).isEqualTo("0987654321"); // Chuẩn hóa thành 0...
        assertThat(testProfile.getDateOfBirth()).isEqualTo(dob);
        assertThat(testProfile.getAge()).isEqualTo((byte) 25); // Tính lại age
        assertThat(testProfile.getSpecialNeeds()).isEqualTo("An chay");
        assertThat(testProfile.getBudget()).isEqualByComparingTo(new BigDecimal("8000000"));
        assertThat(testProfile.getInterests()).contains("Leo núi", "Cắm trại");

        verify(userRepository).save(testUser);
        verify(travelProfileRepository).save(testProfile);
    }

    @Test
    @DisplayName("Cập nhật thất bại khi họ tên để trống")
    void updateProfile_BlankFullName_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("   ");

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Họ và tên không được để trống");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi số điện thoại sai định dạng (không phải 10 số, không bắt đầu bằng 0/+84)")
    void updateProfile_InvalidPhoneNumber_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setPhoneNumber("12345678"); // Thiếu số

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Số điện thoại không hợp lệ");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi ngày sinh ở tương lai (quy tắc 15)")
    void updateProfile_FutureDateOfBirth_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setDateOfBirth(LocalDate.now().plusDays(1));

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ngày sinh không được ở tương lai");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi tuổi tính ra > 120")
    void updateProfile_AgeOver120_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setDateOfBirth(LocalDate.now().minusYears(125));

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không được vượt quá 120");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi ngân sách âm")
    void updateProfile_NegativeBudget_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setBudget(new BigDecimal("-1000"));

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ngân sách dự kiến không được là số âm");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi bio vượt quá 500 ký tự")
    void updateProfile_BioTooLong_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setBio("a".repeat(501));

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không được vượt quá 500 ký tự");
    }

    @Test
    @DisplayName("Cập nhật thất bại khi special_needs vượt quá 300 ký tự")
    void updateProfile_SpecialNeedsTooLong_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setSpecialNeeds("b".repeat(301));

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không được vượt quá 300 ký tự");
    }

    @Test
    @DisplayName("Cập nhật hồ sơ kèm upload avatar hợp lệ (<= 2MB, jpg/png/webp)")
    void updateProfile_WithValidAvatar_Success() throws IOException {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));
        when(travelProfileRepository.findByUser(testUser)).thenReturn(Optional.of(testProfile));

        byte[] validPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0};
        MockMultipartFile avatar = new MockMultipartFile(
                "avatarFile",
                "my_photo.png",
                "image/png",
                validPng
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
    @DisplayName("DEF-80: Chặn tệp đổi đuôi thành .png nhưng nội dung không phải ảnh thật")
    void updateProfile_WithSpoofedAvatarBytes_ThrowsException() {
        when(userRepository.findByEmail("traveler@vietmate.vn")).thenReturn(Optional.of(testUser));

        MockMultipartFile spoofed = new MockMultipartFile(
                "avatarFile",
                "evil.png",
                "image/png",
                "not a real png file".getBytes()
        );

        ProfileUpdateForm form = new ProfileUpdateForm();
        form.setFullName("Nguyen Van A");
        form.setAvatarFile(spoofed);

        assertThatThrownBy(() -> profileService.updateProfile("traveler@vietmate.vn", form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không phải là ảnh hợp lệ");
    }
}
