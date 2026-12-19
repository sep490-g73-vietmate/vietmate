package com.vietmate.community.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.community.dto.AlbumFolderViewDto;
import com.vietmate.community.dto.AlbumPageViewDto;
import com.vietmate.community.dto.PhotoViewDto;
import com.vietmate.community.entity.AlbumFolder;
import com.vietmate.community.entity.Photo;
import com.vietmate.community.repository.AlbumFolderRepository;
import com.vietmate.community.repository.CommentRepository;
import com.vietmate.community.repository.PhotoRepository;
import com.vietmate.community.repository.PostRepository;
import com.vietmate.community.service.impl.GroupPostServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for Task W12-2.1: Album nhóm chia thư mục (UC157).
 * Tests folder creation, renaming, deletion with safe photo migration,
 * default 'Chung' protection, and photo upload by folder.
 */
@ExtendWith(MockitoExtension.class)
class AlbumFolderServiceTest {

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
    private AlbumFolderRepository albumFolderRepository;

    private GroupPostServiceImpl service;

    private final Long tripId = 100L;
    private final Long userId = 10L;
    private final String userEmail = "long@vietmate.com";
    private User testUser;
    private Trip testTrip;

    @BeforeEach
    void setUp() {
        service = new GroupPostServiceImpl(
                postRepository,
                commentRepository,
                photoRepository,
                userRepository,
                tripPermissionService,
                fileStorageService,
                tripRepository,
                null,
                null,
                albumFolderRepository
        );

        testUser = new User();
        testUser.setId(userId);
        testUser.setEmail(userEmail);
        testUser.setFullName("Nguyen Duc Long");

        testTrip = new Trip();
        testTrip.setId(tripId);
        testTrip.setTitle("Chuyen di Da Nang");
        testTrip.setOwnerId(userId);

        lenient().when(userRepository.findByEmail(userEmail)).thenReturn(Optional.of(testUser));
        lenient().when(tripPermissionService.isActiveMember(tripId, userId)).thenReturn(true);
        lenient().when(tripPermissionService.isOwner(tripId, userId)).thenReturn(true);
        lenient().when(tripRepository.findById(tripId)).thenReturn(Optional.of(testTrip));
    }

    @Test
    @DisplayName("createFolder: tạo thư mục thành công khi tên hợp lệ và chưa tồn tại")
    void createFolder_success() {
        when(albumFolderRepository.existsByTripIdAndName(tripId, "Ngay 1")).thenReturn(false);
        AlbumFolder savedFolder = new AlbumFolder(tripId, "Ngay 1", userId, false);
        savedFolder.setId(1L);
        savedFolder.setCreatedAt(LocalDateTime.now());
        when(albumFolderRepository.save(any(AlbumFolder.class))).thenReturn(savedFolder);

        AlbumFolderViewDto dto = service.createFolder(tripId, userEmail, "  Ngay 1  ");

        assertNotNull(dto);
        assertEquals(1L, dto.getId());
        assertEquals("Ngay 1", dto.getName());
        assertFalse(dto.isDefault());
        verify(albumFolderRepository).save(any(AlbumFolder.class));
    }

    @Test
    @DisplayName("createFolder: ném lỗi khi tên thư mục trống hoặc chỉ có khoảng trắng")
    void createFolder_blankName_throwsException() {
        assertThrows(BusinessException.class, () -> service.createFolder(tripId, userEmail, "   "));
        verify(albumFolderRepository, never()).save(any());
    }

    @Test
    @DisplayName("createFolder: ném lỗi khi tên thư mục đã tồn tại trong chuyến đi")
    void createFolder_duplicateName_throwsException() {
        when(albumFolderRepository.existsByTripIdAndName(tripId, "Am thuc")).thenReturn(true);

        assertThrows(BusinessException.class, () -> service.createFolder(tripId, userEmail, "Am thuc"));
        verify(albumFolderRepository, never()).save(any());
    }

    @Test
    @DisplayName("renameFolder: đổi tên thành công khi người đổi là chủ chuyến hoặc người tạo")
    void renameFolder_success() {
        AlbumFolder folder = new AlbumFolder(tripId, "Cu", userId, false);
        folder.setId(2L);
        when(albumFolderRepository.findByIdAndTripId(2L, tripId)).thenReturn(Optional.of(folder));
        when(albumFolderRepository.existsByTripIdAndName(tripId, "Moi")).thenReturn(false);
        when(albumFolderRepository.save(any())).thenReturn(folder);

        AlbumFolderViewDto dto = service.renameFolder(tripId, 2L, userEmail, "Moi");

        assertNotNull(dto);
        assertEquals("Moi", folder.getName());
        verify(albumFolderRepository).save(folder);
    }

    @Test
    @DisplayName("renameFolder: không cho phép đổi tên thư mục mặc định 'Chung'")
    void renameFolder_defaultFolder_throwsException() {
        AlbumFolder defaultFolder = new AlbumFolder(tripId, "Chung", userId, true);
        defaultFolder.setId(1L);
        when(albumFolderRepository.findByIdAndTripId(1L, tripId)).thenReturn(Optional.of(defaultFolder));

        assertThrows(BusinessException.class, () -> service.renameFolder(tripId, 1L, userEmail, "Ten khac"));
        verify(albumFolderRepository, never()).save(any());
    }

    @Test
    @DisplayName("renameFolder: ném AccessDeniedException khi không phải chủ chuyến cũng không phải người tạo")
    void renameFolder_notOwnerOrCreator_throwsAccessDenied() {
        testTrip.setOwnerId(999L); // Trip owned by someone else
        AlbumFolder folder = new AlbumFolder(tripId, "Ngay 1", 999L, false); // created by user 999
        folder.setId(3L);
        when(albumFolderRepository.findByIdAndTripId(3L, tripId)).thenReturn(Optional.of(folder));
        when(tripPermissionService.isOwner(tripId, userId)).thenReturn(false); // not owner

        assertThrows(AccessDeniedException.class, () -> service.renameFolder(tripId, 3L, userEmail, "Moi"));
    }

    @Test
    @DisplayName("deleteFolder: xóa thư mục an toàn và chuyển toàn bộ ảnh sang thư mục mặc định 'Chung'")
    void deleteFolder_safeMigration_success() {
        AlbumFolder folderToDelete = new AlbumFolder(tripId, "Can Xoa", userId, false);
        folderToDelete.setId(5L);
        AlbumFolder defaultFolder = new AlbumFolder(tripId, "Chung", userId, true);
        defaultFolder.setId(1L);

        when(albumFolderRepository.findByIdAndTripId(5L, tripId)).thenReturn(Optional.of(folderToDelete));
        when(albumFolderRepository.findByTripIdAndIsDefaultTrue(tripId)).thenReturn(Optional.of(defaultFolder));

        service.deleteFolder(tripId, 5L, userEmail);

        // Verify photos were safely moved to defaultFolder (id 1L)
        verify(photoRepository).movePhotosToFolder(tripId, 5L, 1L);
        // Verify folder record deleted
        verify(albumFolderRepository).delete(folderToDelete);
    }

    @Test
    @DisplayName("deleteFolder: không cho phép xóa thư mục mặc định 'Chung'")
    void deleteFolder_defaultFolder_throwsException() {
        AlbumFolder defaultFolder = new AlbumFolder(tripId, "Chung", userId, true);
        defaultFolder.setId(1L);
        when(albumFolderRepository.findByIdAndTripId(1L, tripId)).thenReturn(Optional.of(defaultFolder));

        assertThrows(BusinessException.class, () -> service.deleteFolder(tripId, 1L, userEmail));
        verify(albumFolderRepository, never()).delete(any());
    }

    @Test
    @DisplayName("uploadAlbumPhotos: lưu ảnh kèm folderId được chỉ định")
    void uploadAlbumPhotos_withFolderId_success() throws Exception {
        byte[] validJpgBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("photos", "test.jpg", "image/jpeg", validJpgBytes);
        StoredFile stored = new StoredFile("trips/100/album/photo1.jpg", "test.jpg", "image/jpeg", (long) validJpgBytes.length);
        when(fileStorageService.store(any(), anyString(), any())).thenReturn(stored);

        AlbumFolder targetFolder = new AlbumFolder(tripId, "Checkin", userId, false);
        targetFolder.setId(7L);
        when(albumFolderRepository.findByIdAndTripId(7L, tripId)).thenReturn(Optional.of(targetFolder));

        Photo saved = new Photo(tripId, userId, null, 7L, stored.path(), null);
        saved.setId(99L);
        when(photoRepository.save(any())).thenReturn(saved);

        List<PhotoViewDto> result = service.uploadAlbumPhotos(tripId, 7L, userEmail, List.of(file));

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(7L, result.get(0).getFolderId());
        verify(photoRepository).save(argThat(p -> p.getFolderId() != null && p.getFolderId().equals(7L)));
    }

    @Test
    @DisplayName("DEF-77: uploadAlbumPhotos tự chuyển về thư mục mặc định 'Chung' khi thư mục chọn đã bị xóa")
    void uploadAlbumPhotos_deletedFolderFallsBackToDefault() throws Exception {
        byte[] validJpgBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("photos", "test.jpg", "image/jpeg", validJpgBytes);
        StoredFile stored = new StoredFile("trips/100/album/photo2.jpg", "test.jpg", "image/jpeg", (long) validJpgBytes.length);
        when(fileStorageService.store(any(), anyString(), any())).thenReturn(stored);

        when(albumFolderRepository.findByIdAndTripId(7L, tripId)).thenReturn(Optional.empty());
        AlbumFolder defaultFolder = new AlbumFolder(tripId, "Chung", userId, true);
        defaultFolder.setId(1L);
        when(albumFolderRepository.findByTripIdAndIsDefaultTrue(tripId)).thenReturn(Optional.of(defaultFolder));

        Photo saved = new Photo(tripId, userId, null, 1L, stored.path(), null);
        saved.setId(100L);
        when(photoRepository.save(any())).thenReturn(saved);

        List<PhotoViewDto> result = service.uploadAlbumPhotos(tripId, 7L, userEmail, List.of(file));

        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(1L, result.get(0).getFolderId());
        verify(photoRepository).save(argThat(p -> p.getFolderId() != null && p.getFolderId().equals(1L)));
    }

    @Test
    @DisplayName("getAlbumPage: lọc theo folderId trả về ảnh của thư mục đó")
    void getAlbumPage_withFolderId_filtersPhotos() {
        AlbumFolder folder = new AlbumFolder(tripId, "Checkin", userId, false);
        folder.setId(8L);
        when(albumFolderRepository.findByTripIdOrderByIsDefaultDescCreatedAtAscIdAsc(tripId)).thenReturn(List.of(folder));

        Photo photoInFolder = new Photo(tripId, userId, null, 8L, "path1.jpg", "caption");
        photoInFolder.setId(101L);
        when(photoRepository.findByTripIdAndFolderIdOrderByCreatedAtDescIdDesc(tripId, 8L)).thenReturn(List.of(photoInFolder));

        AlbumPageViewDto page = service.getAlbumPage(tripId, 8L, userEmail);

        assertNotNull(page);
        assertEquals(8L, page.getSelectedFolderId());
        assertEquals("Checkin", page.getSelectedFolderName());
        assertFalse(page.isViewingAll());
        assertEquals(1, page.getPhotos().size());
        assertEquals(8L, page.getPhotos().get(0).getFolderId());
    }
}
