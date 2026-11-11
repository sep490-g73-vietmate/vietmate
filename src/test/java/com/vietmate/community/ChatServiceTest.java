package com.vietmate.community;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.common.storage.FileRules;
import com.vietmate.common.storage.FileStorageException;
import com.vietmate.common.storage.FileStorageService;
import com.vietmate.common.storage.StoredFile;
import com.vietmate.community.dto.ChatMessageDto;
import com.vietmate.community.dto.ChatRoomViewDto;
import com.vietmate.community.dto.SendMessageRequest;
import com.vietmate.community.entity.Message;
import com.vietmate.community.entity.MessageStatus;
import com.vietmate.community.repository.MessageRepository;
import com.vietmate.community.service.ChatService;
import com.vietmate.community.service.impl.ChatServiceImpl;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private MessageRepository messageRepository;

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

    private ChatService chatService;

    private User currentUser;
    private User otherUser;

    @BeforeEach
    void setUp() {
        chatService = new ChatServiceImpl(
                messageRepository,
                userRepository,
                tripPermissionService,
                fileStorageService,
                tripRepository,
                entityManager,
                null
        );

        currentUser = new User();
        currentUser.setId(1L);
        currentUser.setEmail("current@vietmate.vn");
        currentUser.setUsername("nguyenvana");
        currentUser.setFullName("Nguyen Van A");
        currentUser.setAvatarUrl("/images/a.png");
        currentUser.setVerified(true);

        otherUser = new User();
        otherUser.setId(2L);
        otherUser.setEmail("other@vietmate.vn");
        otherUser.setUsername("tranthib");
        otherUser.setFullName("Tran Thi B");
        otherUser.setAvatarUrl("/images/b.png");
        otherUser.setVerified(false);
    }

    @Test
    @DisplayName("shouldReturnMessageHistoryWhenUserIsActiveMember: Enforces GBR-07, GBR-09, DR-28")
    void shouldReturnMessageHistoryWhenUserIsActiveMember() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        Message msg1 = new Message(tripId, currentUser.getId(), "Hello group!", null);
        msg1.setId(101L);
        msg1.setCreatedAt(LocalDateTime.now().minusHours(2));

        Message msg2 = new Message(tripId, otherUser.getId(), "Hi there!", "[\"trips/10/chat/pic1.jpg\"]");
        msg2.setId(102L);
        msg2.setCreatedAt(LocalDateTime.now().minusHours(1));

        when(messageRepository.findByTripIdAndStatusOrderByCreatedAtAsc(tripId, MessageStatus.VISIBLE))
                .thenReturn(List.of(msg1, msg2));
        when(userRepository.findAllById(anySet())).thenReturn(List.of(currentUser, otherUser));

        List<ChatMessageDto> history = chatService.getMessageHistory(tripId, currentUser.getEmail());

        assertThat(history).hasSize(2);
        assertThat(history.get(0).getId()).isEqualTo(101L);
        assertThat(history.get(0).getContent()).isEqualTo("Hello group!");
        assertThat(history.get(0).isMe()).isTrue();
        assertThat(history.get(0).getSenderName()).isEqualTo("Nguyen Van A");

        assertThat(history.get(1).getId()).isEqualTo(102L);
        assertThat(history.get(1).getContent()).isEqualTo("Hi there!");
        assertThat(history.get(1).isMe()).isFalse();
        assertThat(history.get(1).getSenderName()).isEqualTo("Tran Thi B");
        assertThat(history.get(1).getImageUrls()).containsExactly("trips/10/chat/pic1.jpg");
        assertThat(history.get(1).getDisplayImageUrls()).containsExactly("/trips/10/chat/files/pic1.jpg");

        verify(tripPermissionService).requireMember(tripId, currentUser.getId());
        verify(messageRepository).findByTripIdAndStatusOrderByCreatedAtAsc(tripId, MessageStatus.VISIBLE);
    }

    @Test
    @DisplayName("shouldThrowAccessDeniedWhenUserIsNotActiveMemberOnGetHistory: Enforces GBR-07, DR-28")
    void shouldThrowAccessDeniedWhenUserIsNotActiveMemberOnGetHistory() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doThrow(new AccessDeniedException("Not a member of trip 10"))
                .when(tripPermissionService).requireMember(tripId, currentUser.getId());

        assertThatThrownBy(() -> chatService.getMessageHistory(tripId, currentUser.getEmail()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Not a member");

        verify(messageRepository, never()).findByTripIdAndStatusOrderByCreatedAtAsc(anyLong(), any());
    }

    @Test
    @DisplayName("shouldSendMessageSuccessfullyWithValidContent: Enforces GBR-08, GBR-09")
    void shouldSendMessageSuccessfullyWithValidContent() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> {
            Message m = invocation.getArgument(0);
            m.setId(201L);
            m.setCreatedAt(LocalDateTime.now());
            return m;
        });

        SendMessageRequest request = new SendMessageRequest("Let us meet at 8 AM.");
        ChatMessageDto result = chatService.sendMessage(tripId, currentUser.getEmail(), request, null);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo(201L);
        assertThat(result.getContent()).isEqualTo("Let us meet at 8 AM.");
        assertThat(result.isMe()).isTrue();
        assertThat(result.getSenderName()).isEqualTo("Nguyen Van A");

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(captor.capture());
        Message captured = captor.getValue();
        assertThat(captured.getTripId()).isEqualTo(tripId);
        assertThat(captured.getSenderId()).isEqualTo(currentUser.getId());
        assertThat(captured.getContent()).isEqualTo("Let us meet at 8 AM.");
        assertThat(captured.getStatus()).isEqualTo(MessageStatus.VISIBLE);
        assertThat(captured.getImagePaths()).isNull();
    }

    @Test
    @DisplayName("shouldSendMessageWithPhotosSuccessfully: Enforces GBR-08, DR-29")
    void shouldSendMessageWithPhotosSuccessfully() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        MockMultipartFile photo1 = new MockMultipartFile("photos", "view1.jpg", "image/jpeg", "image1".getBytes());
        MockMultipartFile photo2 = new MockMultipartFile("photos", "view2.png", "image/png", "image2".getBytes());

        when(fileStorageService.store(eq(photo1), eq("trips/10/chat"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/10/chat/uuid1.jpg", "view1.jpg", "image/jpeg", 6));
        when(fileStorageService.store(eq(photo2), eq("trips/10/chat"), any(FileRules.class)))
                .thenReturn(new StoredFile("trips/10/chat/uuid2.png", "view2.png", "image/png", 6));

        when(messageRepository.save(any(Message.class))).thenAnswer(invocation -> {
            Message m = invocation.getArgument(0);
            m.setId(202L);
            m.setCreatedAt(LocalDateTime.now());
            return m;
        });

        SendMessageRequest request = new SendMessageRequest("Check these scenery pictures!");
        ChatMessageDto result = chatService.sendMessage(tripId, currentUser.getEmail(), request, List.of(photo1, photo2));

        assertThat(result).isNotNull();
        assertThat(result.getImageUrls()).containsExactly("trips/10/chat/uuid1.jpg", "trips/10/chat/uuid2.png");
        assertThat(result.getDisplayImageUrls()).containsExactly("/trips/10/chat/files/uuid1.jpg", "/trips/10/chat/files/uuid2.png");

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(messageRepository).save(captor.capture());
        Message captured = captor.getValue();
        assertThat(captured.getImagePaths()).isEqualTo("[\"trips/10/chat/uuid1.jpg\",\"trips/10/chat/uuid2.png\"]");
    }

    @Test
    @DisplayName("shouldRejectMessageWhenBothContentAndPhotosAreEmpty: Enforces chk_messages_body")
    void shouldRejectMessageWhenBothContentAndPhotosAreEmpty() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        SendMessageRequest emptyRequest = new SendMessageRequest("   ");

        assertThatThrownBy(() -> chatService.sendMessage(tripId, currentUser.getEmail(), emptyRequest, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Tin nhắn phải có nội dung hoặc ít nhất một hình ảnh");

        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("shouldRejectMessageWhenContentExceeds1000Chars: Enforces GBR-08")
    void shouldRejectMessageWhenContentExceeds1000Chars() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        String longContent = "a".repeat(1001);
        SendMessageRequest request = new SendMessageRequest(longContent);

        assertThatThrownBy(() -> chatService.sendMessage(tripId, currentUser.getEmail(), request, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("không được vượt quá 1.000 ký tự");

        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("shouldRejectMessageWhenPhotosExceedFive: Enforces GBR-08, DR-29")
    void shouldRejectMessageWhenPhotosExceedFive() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        List<MultipartFile> sixPhotos = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            sixPhotos.add(new MockMultipartFile("photos", "pic" + i + ".jpg", "image/jpeg", ("content" + i).getBytes()));
        }

        SendMessageRequest request = new SendMessageRequest("Too many pictures!");

        assertThatThrownBy(() -> chatService.sendMessage(tripId, currentUser.getEmail(), request, sixPhotos))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("tối đa 5 hình ảnh");

        verify(fileStorageService, never()).store(any(), any(), any());
        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("shouldThrowAccessDeniedWhenUserIsNotActiveMemberOnSendMessage: Enforces GBR-07, DR-28")
    void shouldThrowAccessDeniedWhenUserIsNotActiveMemberOnSendMessage() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doThrow(new AccessDeniedException("Not a member of trip 10"))
                .when(tripPermissionService).requireMember(tripId, currentUser.getId());

        SendMessageRequest request = new SendMessageRequest("Trying to send message without membership");

        assertThatThrownBy(() -> chatService.sendMessage(tripId, currentUser.getEmail(), request, null))
                .isInstanceOf(AccessDeniedException.class);

        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("shouldBuildChatRoomViewWithTripAndActiveMembers: Populates SCR-26 header & active members (UC068)")
    void shouldBuildChatRoomViewWithTripAndActiveMembers() {
        Long tripId = 3L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        Trip trip = new Trip();
        trip.setId(tripId);
        trip.setOwnerId(currentUser.getId());
        trip.setTitle("Phượt Hà Giang mùa hoa");
        trip.setDestination("Hà Giang");
        trip.setStartDate(LocalDate.of(2026, 11, 20));
        trip.setEndDate(LocalDate.of(2026, 11, 23));
        trip.setPartySize((byte) 4);
        trip.setStatus(TripStatus.UPCOMING);
        when(tripRepository.findById(tripId)).thenReturn(Optional.of(trip));

        TripMember m2 = new TripMember(tripId, otherUser.getId(), TripRole.MEMBER);
        TripMember m1 = new TripMember(tripId, currentUser.getId(), TripRole.OWNER);

        when(entityManager.createQuery(anyString(), eq(TripMember.class))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("tripId"), eq(tripId))).thenReturn(memberQuery);
        when(memberQuery.setParameter(eq("status"), eq(MemberStatus.ACTIVE))).thenReturn(memberQuery);
        when(memberQuery.getResultList()).thenReturn(List.of(m2, m1));
        when(userRepository.findAllById(anySet())).thenReturn(List.of(currentUser, otherUser));

        ChatRoomViewDto view = chatService.getChatRoomView(tripId, currentUser.getEmail());

        assertThat(view.getTripId()).isEqualTo(tripId);
        assertThat(view.getTripTitle()).isEqualTo("Phượt Hà Giang mùa hoa");
        assertThat(view.getDestination()).isEqualTo("Hà Giang");
        assertThat(view.getStatusLabel()).isEqualTo("Sắp khởi hành");
        assertThat(view.getDateRangeLabel()).isEqualTo("20/11 - 23/11/2026 (4N3Đ)");
        assertThat(view.getCurrentUserRoleLabel()).isEqualTo("Trưởng nhóm");
        assertThat(view.getActiveMemberCount()).isEqualTo(2);
        assertThat(view.getPartySize()).isEqualTo(4);
        assertThat(view.getMembers()).hasSize(2);
        // Owner sorted first
        assertThat(view.getMembers().get(0).getFullName()).isEqualTo("Nguyen Van A");
        assertThat(view.getMembers().get(0).isOwner()).isTrue();
        assertThat(view.getMembers().get(0).getRoleLabel()).isEqualTo("Trưởng nhóm");
        assertThat(view.getMembers().get(1).getFullName()).isEqualTo("Tran Thi B");
        assertThat(view.getMembers().get(1).getRoleLabel()).isEqualTo("Thành viên");
    }

    @Test
    @DisplayName("shouldLoadChatAttachmentWhenUserIsActiveMember: Enforces GBR-07 and loads file safely")
    void shouldLoadChatAttachmentWhenUserIsActiveMember() {
        Long tripId = 10L;
        ByteArrayResource expectedResource = new ByteArrayResource("jpeg-bytes".getBytes());
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());
        when(fileStorageService.load("trips/10/chat/uuid1.jpg")).thenReturn(expectedResource);

        Resource loaded = chatService.loadChatAttachment(tripId, "uuid1.jpg", currentUser.getEmail());

        assertThat(loaded).isSameAs(expectedResource);
        verify(tripPermissionService).requireMember(tripId, currentUser.getId());
        verify(fileStorageService).load("trips/10/chat/uuid1.jpg");
    }

    @Test
    @DisplayName("shouldRejectLoadChatAttachmentWhenPathTraversalAttempted: Blocks '../' path traversal")
    void shouldRejectLoadChatAttachmentWhenPathTraversalAttempted() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doNothing().when(tripPermissionService).requireMember(tripId, currentUser.getId());

        assertThatThrownBy(() -> chatService.loadChatAttachment(tripId, "../private/id-card.jpg", currentUser.getEmail()))
                .isInstanceOf(FileStorageException.class)
                .hasMessageContaining("Đường dẫn tệp không hợp lệ");

        verify(fileStorageService, never()).load(anyString());
    }

    @Test
    @DisplayName("shouldThrowAccessDeniedWhenNonMemberLoadsChatAttachment: Enforces GBR-07, DR-28 on chat photos")
    void shouldThrowAccessDeniedWhenNonMemberLoadsChatAttachment() {
        Long tripId = 10L;
        when(userRepository.findByEmail(currentUser.getEmail())).thenReturn(Optional.of(currentUser));
        doThrow(new AccessDeniedException("Removed member cannot view chat"))
                .when(tripPermissionService).requireMember(tripId, currentUser.getId());

        assertThatThrownBy(() -> chatService.loadChatAttachment(tripId, "uuid1.jpg", currentUser.getEmail()))
                .isInstanceOf(AccessDeniedException.class);

        verify(fileStorageService, never()).load(anyString());
    }
}
