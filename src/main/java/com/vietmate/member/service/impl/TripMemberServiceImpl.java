package com.vietmate.member.service.impl;

import com.vietmate.expense.service.SettlementService;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.SuggestionView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.MemberSuggestion;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.repository.MemberSuggestionRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.OwnerElectionService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
public class TripMemberServiceImpl implements TripMemberService {

    static final int MAX_MESSAGE = 500;

    private final TripMemberRepository memberRepository;
    private final MemberSuggestionRepository suggestionRepository;
    private final TripPermissionService permissionService;
    private final CurrentUserService currentUserService;
    private final CompanionReviewRepository reviewRepository;
    private final ItineraryService itineraryService;
    private final InvitationService invitationService;
    private final NotificationService notificationService;
    private final OwnerElectionService electionService;
    private final Clock clock;

    public TripMemberServiceImpl(TripMemberRepository memberRepository, MemberSuggestionRepository suggestionRepository,
                                 TripPermissionService permissionService, CurrentUserService currentUserService,
                                 CompanionReviewRepository reviewRepository, ItineraryService itineraryService,
                                 InvitationService invitationService, NotificationService notificationService,
                                 OwnerElectionService electionService, Optional<Clock> clock) {
        this.electionService = electionService;
        this.memberRepository = memberRepository;
        this.suggestionRepository = suggestionRepository;
        this.permissionService = permissionService;
        this.currentUserService = currentUserService;
        this.reviewRepository = reviewRepository;
        this.itineraryService = itineraryService;
        this.invitationService = invitationService;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    /** DEF-64: optional so the member module does not need the expense module in its unit tests. */
    private SettlementService settlementService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSettlementService(@org.springframework.context.annotation.Lazy SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    private boolean hasOpenBalance(Long tripId, Long userId) {
        return settlementService != null && settlementService.hasOpenBalance(tripId, userId);
    }

    private static String expensePage(Long tripId) {
        return "/trips/" + tripId + "/group/expenses";
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberView> list(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        return memberRepository.findByTripIdAndStatus(tripId, MemberStatus.ACTIVE).stream()
                .sorted(Comparator.comparing((TripMember m) -> m.getRole() != TripRole.OWNER)
                        .thenComparing(TripMember::getJoinedAt))
                .map(m -> {
                    UserBrief u = currentUserService.brief(m.getUserId());
                    return new MemberView(u.id(), u.fullName(), u.username(), u.avatarUrl(), m.getRole(), m.getJoinedAt(),
                            reviewRepository.getAverageRatingForUser(u.id()));
                })
                .toList();
    }

    // ------------------------------------------------------------------ UC064 suggest a new member (GBR-18)

    @Override
    @Transactional
    public Long suggest(Long tripId, Long userId, String target, String message) {
        permissionService.requireMember(tripId, userId);
        if (permissionService.isOwner(tripId, userId)) {
            throw new MemberRuleException("Chủ chuyến mời trực tiếp ở mục Mời thành viên.");
        }
        TripBrief trip = itineraryService.brief(tripId);
        requireNotStarted(trip);
        String value = target == null ? "" : target.trim();
        if (value.isEmpty()) {
            throw new MemberRuleException("Hãy nhập tên tài khoản hoặc email của người muốn đề xuất.");
        }
        UserBrief person = (value.contains("@") ? currentUserService.findByEmail(value) : currentUserService.findByUsername(value))
                .orElseThrow(() -> new MemberRuleException("Không tìm thấy tài khoản này trên VietMate."));
        if (permissionService.isActiveMember(tripId, person.id())) {
            throw new MemberRuleException("Người này đã là thành viên của chuyến đi.");
        }
        if (suggestionRepository.existsPending(tripId, person.id())) {
            throw new MemberRuleException("Người này đang có đề xuất hoặc yêu cầu tham gia chờ chủ chuyến xử lý.");
        }
        String text = message == null || message.isBlank() ? null : message.trim();
        if (text != null && text.length() > MAX_MESSAGE) {
            throw new MemberRuleException("Lời nhắn tối đa " + MAX_MESSAGE + " ký tự.");
        }
        Long id = suggestionRepository.save(new MemberSuggestion(tripId, person.id(), userId, text)).getId();
        notificationService.notify(trip.ownerId(), NotificationType.JOIN_REQUEST, "Đề xuất thành viên mới",
                currentUserService.brief(userId).fullName() + " đề xuất mời " + person.fullName() + " vào chuyến \""
                        + trip.title() + "\".", "/trips/" + tripId + "/members");
        return id;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SuggestionView> pendingSuggestions(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        return suggestionRepository.findPending(tripId).stream().map(s -> {
            UserBrief person = currentUserService.brief(s.getUserId());
            String by = currentUserService.brief(s.getSuggestedBy()).fullName();
            return new SuggestionView(s.getId(), person.id(), person.fullName(), person.username(), by, s.getMessage(),
                    s.getCreatedAt());
        }).toList();
    }

    @Override
    @Transactional
    public void approveSuggestion(Long tripId, Long suggestionId, Long ownerId, String baseUrl) {
        permissionService.requireOwner(tripId, ownerId);
        MemberSuggestion s = pending(tripId, suggestionId);
        UserBrief person = currentUserService.brief(s.getUserId());
        invitationService.invite(tripId, ownerId, person.username(), s.getMessage(), baseUrl);
        s.respond(MemberSuggestion.APPROVED, LocalDateTime.now(clock));
        suggestionRepository.save(s);
        notificationService.notify(s.getSuggestedBy(), NotificationType.JOIN_REQUEST, "Đề xuất được chấp nhận",
                "Chủ chuyến đã gửi lời mời cho " + person.fullName() + ".", "/trips/" + tripId + "/members");
    }

    @Override
    @Transactional
    public void rejectSuggestion(Long tripId, Long suggestionId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        MemberSuggestion s = pending(tripId, suggestionId);
        s.respond(MemberSuggestion.REJECTED, LocalDateTime.now(clock));
        suggestionRepository.save(s);
        notificationService.notify(s.getSuggestedBy(), NotificationType.JOIN_REQUEST, "Đề xuất không được chấp nhận",
                "Chủ chuyến không mời " + currentUserService.brief(s.getUserId()).fullName() + ".",
                "/trips/" + tripId + "/members");
    }

    // ------------------------------------------------------------------ UC065 leave, UC111 remove

    @Override
    @Transactional
    public boolean leave(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        if (permissionService.isOwner(tripId, userId)) {
            electionService.start(tripId, userId);
            return false;
        }
        TripBrief trip = itineraryService.brief(tripId);
        if (trip.status() == TripStatus.COMPLETED) {
            throw new MemberRuleException("Chuyến đi đã kết thúc.");
        }
        TripMember m = active(tripId, userId);
        m.setStatus(MemberStatus.LEFT);
        m.setLeftAt(LocalDateTime.now(clock));
        memberRepository.save(m);
        notificationService.notify(trip.ownerId(), NotificationType.SYSTEM, "Thành viên rời chuyến",
                currentUserService.brief(userId).fullName() + " đã rời chuyến \"" + trip.title() + "\".",
                "/trips/" + tripId + "/members");
        if (hasOpenBalance(tripId, userId)) {   // DEF-64: the expense page stays open until the debts are settled
            notificationService.notify(userId, NotificationType.SYSTEM, "Bạn đã rời chuyến đi",
                    "Bạn đã rời chuyến \"" + trip.title() + "\" nhưng còn khoản chi chưa thanh toán xong. "
                            + "Mở trang Chi tiêu của chuyến để trả hoặc xác nhận đã nhận tiền.", expensePage(tripId));
        }
        return true;
    }

    @Override
    @Transactional
    public void remove(Long tripId, Long memberUserId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        if (ownerId.equals(memberUserId)) {
            throw new MemberRuleException("Chủ chuyến không thể tự xóa mình khỏi chuyến.");
        }
        TripBrief trip = itineraryService.brief(tripId);
        if (trip.status() == TripStatus.COMPLETED) {
            throw new MemberRuleException("Chuyến đi đã kết thúc.");
        }
        TripMember m = active(tripId, memberUserId);
        m.setStatus(MemberStatus.REMOVED);
        m.setLeftAt(LocalDateTime.now(clock));
        memberRepository.save(m);
        boolean debts = hasOpenBalance(tripId, memberUserId);   // DEF-64
        notificationService.notify(memberUserId, NotificationType.SYSTEM, "Bạn không còn trong chuyến đi",
                "Chủ chuyến đã xóa bạn khỏi chuyến \"" + trip.title() + "\"."
                        + (debts ? " Bạn còn khoản chi chưa thanh toán xong, mở trang Chi tiêu của chuyến để trả hoặc xác nhận đã nhận tiền." : ""),
                debts ? expensePage(tripId) : "/itineraries");
    }

    // ------------------------------------------------------------------ helpers

    private MemberSuggestion pending(Long tripId, Long suggestionId) {
        MemberSuggestion s = suggestionRepository.findSuggestion(suggestionId, tripId)
                .orElseThrow(() -> new NoSuchElementException("Suggestion " + suggestionId));
        if (!MemberSuggestion.PENDING.equals(s.getStatus())) {
            throw new MemberRuleException("Đề xuất này đã được xử lý.");
        }
        return s;
    }

    private TripMember active(Long tripId, Long userId) {
        return memberRepository.findByTripIdAndUserId(tripId, userId)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException("Not an active member of trip " + tripId));
    }

    private void requireNotStarted(TripBrief trip) {
        if (trip.status() == TripStatus.COMPLETED || trip.status() == TripStatus.ONGOING
                || (trip.startDate() != null && !trip.startDate().isAfter(LocalDate.now(clock)))) {
            throw new MemberRuleException("Chuyến đi đã bắt đầu hoặc kết thúc.");
        }
    }
}
