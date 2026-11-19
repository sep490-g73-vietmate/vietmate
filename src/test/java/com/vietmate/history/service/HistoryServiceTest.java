package com.vietmate.history.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.entity.UserRole;
import com.vietmate.account.entity.UserStatus;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.BusinessException;
import com.vietmate.history.dto.CompanionReviewDto;
import com.vietmate.history.dto.CreateReviewRequest;
import com.vietmate.history.dto.RecommendedTripDto;
import com.vietmate.history.dto.ShareRecommendedTripRequest;
import com.vietmate.history.dto.TripHistoryDto;
import com.vietmate.history.entity.CompanionReview;
import com.vietmate.history.entity.RecommendedTrip;
import com.vietmate.history.entity.RecommendedTripStatus;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.history.repository.RecommendedTripRepository;
import com.vietmate.history.service.impl.HistoryServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HistoryServiceTest {

    @Mock
    private TripRepository tripRepository;

    @Mock
    private TripMemberRepository tripMemberRepository;

    @Mock
    private CompanionReviewRepository companionReviewRepository;

    @Mock
    private RecommendedTripRepository recommendedTripRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    @Mock
    private MessageSource messageSource;

    @InjectMocks
    private HistoryServiceImpl historyService;

    private User traveler;
    private User owner;
    private Trip trip;
    private TripMember travelerMember;
    private TripMember ownerMember;

    @BeforeEach
    void setUp() {
        traveler = new User();
        traveler.setId(101L);
        traveler.setEmail("traveler.test@vietmate.vn");
        traveler.setFullName("Nguyen Traveler");
        traveler.setRole(UserRole.TRAVELER);
        traveler.setStatus(UserStatus.ACTIVE);

        owner = new User();
        owner.setId(202L);
        owner.setEmail("owner.test@vietmate.vn");
        owner.setFullName("Tran Owner");
        owner.setRole(UserRole.TRAVELER);
        owner.setStatus(UserStatus.ACTIVE);

        trip = new Trip();
        trip.setId(303L);
        trip.setTitle("Hanh trinh Da Nang");
        trip.setDestination("Da Nang");
        trip.setStartDate(LocalDate.now().minusDays(5));
        trip.setEndDate(LocalDate.now().minusDays(2));
        trip.setBudget(BigDecimal.valueOf(4000000));
        trip.setPartySize((byte) 4);
        trip.setStatus(TripStatus.COMPLETED);
        trip.setOwnerId(owner.getId());

        travelerMember = new TripMember(trip.getId(), traveler.getId(), TripRole.MEMBER);
        travelerMember.setStatus(MemberStatus.ACTIVE);

        ownerMember = new TripMember(trip.getId(), owner.getId(), TripRole.OWNER);
        ownerMember.setStatus(MemberStatus.ACTIVE);
    }

    @Test
    @DisplayName("UC055: Lay danh sach lich su chuyen di hoan thanh")
    void testGetTripHistory() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripMemberRepository.findTripIds(traveler.getId(), MemberStatus.ACTIVE))
                .thenReturn(List.of(trip.getId()));
        when(tripRepository.findByIdInOrderByStartDateDesc(List.of(trip.getId()))).thenReturn(List.of(trip));
        when(tripMemberRepository.countByTripIdAndStatus(trip.getId(), MemberStatus.ACTIVE)).thenReturn(4L);
        when(recommendedTripRepository.existsByTripId(trip.getId())).thenReturn(false);
        when(companionReviewRepository.countByTripId(trip.getId())).thenReturn(2L);

        List<TripHistoryDto> result = historyService.getTripHistory(traveler.getEmail());
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals(trip.getId(), result.get(0).getTripId());
    }

    @Test
    @DisplayName("UC056: Lay chi tiet lich su chuyen di")
    void testGetTripHistoryDetail() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(trip.getId(), traveler.getId()))
                .thenReturn(Optional.of(travelerMember));
        when(tripMemberRepository.countByTripIdAndStatus(trip.getId(), MemberStatus.ACTIVE)).thenReturn(4L);
        when(recommendedTripRepository.existsByTripId(trip.getId())).thenReturn(false);
        when(companionReviewRepository.countByTripId(trip.getId())).thenReturn(1L);

        TripHistoryDto detail = historyService.getTripHistoryDetail(trip.getId(), traveler.getEmail());
        assertNotNull(detail);
        assertEquals(trip.getId(), detail.getTripId());
        assertEquals("Da Nang", detail.getDestination());
    }

    @Test
    @DisplayName("UC067/GBR-14: Danh gia ban dong hanh thanh cong")
    void testSubmitCompanionReviewSuccess() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(trip.getId(), traveler.getId()))
                .thenReturn(Optional.of(travelerMember));
        when(tripMemberRepository.findByTripIdAndUserId(trip.getId(), owner.getId()))
                .thenReturn(Optional.of(ownerMember));
        when(companionReviewRepository.existsByTripIdAndReviewerIdAndRevieweeId(trip.getId(), traveler.getId(), owner.getId()))
                .thenReturn(false);

        CompanionReview saved = new CompanionReview(trip.getId(), traveler.getId(), owner.getId(), (byte) 5, "Chu chuyen rat tot");
        saved.setCriteriaScore((byte) 5);
        when(companionReviewRepository.save(any(CompanionReview.class))).thenReturn(saved);
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));

        CreateReviewRequest req = new CreateReviewRequest(owner.getId(), (byte) 5, (byte) 5, "Chu chuyen rat tot");
        CompanionReviewDto dto = historyService.submitCompanionReview(trip.getId(), traveler.getEmail(), req);

        assertNotNull(dto);
        assertEquals((byte) 5, dto.getRating());
        assertEquals((byte) 5, dto.getCriteriaScore());
        assertTrue(dto.isRevieweeOwner());
    }

    @Test
    @DisplayName("UC067/DR-37: Chan tu danh gia ban than")
    void testSubmitReviewSelfForbidden() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));

        CreateReviewRequest req = new CreateReviewRequest(traveler.getId(), (byte) 5, null, "Self review");
        assertThrows(BusinessException.class, () ->
                historyService.submitCompanionReview(trip.getId(), traveler.getEmail(), req));
    }

    @Test
    @DisplayName("UC067/GBR-14: Chan danh gia khi chua COMPLETED")
    void testSubmitReviewNotCompleted() {
        trip.setStatus(TripStatus.ONGOING);
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));

        CreateReviewRequest req = new CreateReviewRequest(owner.getId(), (byte) 5, null, "Chua hoan thanh");
        assertThrows(BusinessException.class, () ->
                historyService.submitCompanionReview(trip.getId(), traveler.getEmail(), req));
    }

    @Test
    @DisplayName("UC067/DR-37: Chan danh gia trung lap")
    void testSubmitReviewDuplicate() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(trip.getId(), traveler.getId()))
                .thenReturn(Optional.of(travelerMember));
        when(tripMemberRepository.findByTripIdAndUserId(trip.getId(), owner.getId()))
                .thenReturn(Optional.of(ownerMember));
        when(companionReviewRepository.existsByTripIdAndReviewerIdAndRevieweeId(trip.getId(), traveler.getId(), owner.getId()))
                .thenReturn(true);

        CreateReviewRequest req = new CreateReviewRequest(owner.getId(), (byte) 4, null, "Trung lap");
        assertThrows(BusinessException.class, () ->
                historyService.submitCompanionReview(trip.getId(), traveler.getEmail(), req));
    }

    @Test
    @DisplayName("UC117/GBR-15: Chu chuyen chia se de xuat thanh cong")
    void testShareRecommendedTripSuccess() {
        when(userRepository.findByEmail(owner.getEmail())).thenReturn(Optional.of(owner));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));
        when(recommendedTripRepository.existsByTripId(trip.getId())).thenReturn(false);

        RecommendedTrip rec = new RecommendedTrip(trip.getId(), owner.getId(), "De xuat Da Nang", "Kham pha Hoi An");
        when(recommendedTripRepository.save(any(RecommendedTrip.class))).thenReturn(rec);

        ShareRecommendedTripRequest req = new ShareRecommendedTripRequest("De xuat Da Nang", "Kham pha Hoi An");
        RecommendedTripDto dto = historyService.shareRecommendedTrip(trip.getId(), owner.getEmail(), req);

        assertNotNull(dto);
        assertEquals("De xuat Da Nang", dto.getTitle());
        assertEquals(RecommendedTripStatus.VISIBLE, dto.getStatus());
    }

    @Test
    @DisplayName("UC117/GBR-15: Chan chia se khi khong phai chu chuyen")
    void testShareRecommendedTripNotOwner() {
        when(userRepository.findByEmail(traveler.getEmail())).thenReturn(Optional.of(traveler));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));

        ShareRecommendedTripRequest req = new ShareRecommendedTripRequest("Title", "Summary");
        assertThrows(AccessDeniedException.class, () ->
                historyService.shareRecommendedTrip(trip.getId(), traveler.getEmail(), req));
    }

    @Test
    @DisplayName("UC118: Chu chuyen huy chia se de xuat")
    void testUnshareRecommendedTripSuccess() {
        when(userRepository.findByEmail(owner.getEmail())).thenReturn(Optional.of(owner));
        when(tripRepository.findById(trip.getId())).thenReturn(Optional.of(trip));

        historyService.unshareRecommendedTrip(trip.getId(), owner.getEmail());
        verify(recommendedTripRepository, times(1)).deleteByTripId(trip.getId());
    }
}
