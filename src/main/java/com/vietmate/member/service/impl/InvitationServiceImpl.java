package com.vietmate.member.service.impl;

import com.vietmate.account.entity.InvitePermission;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.common.mail.EmailService;
import com.vietmate.common.util.TokenUtil;
import com.vietmate.history.repository.CompanionReviewRepository;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.dto.TripPreview;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.InvitationView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.entity.Invitation;
import com.vietmate.member.entity.InvitationStatus;
import com.vietmate.member.entity.InvitationType;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripCriteria;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.repository.InvitationRepository;
import com.vietmate.member.repository.TripCriteriaRepository;
import com.vietmate.member.repository.TripMemberRepository;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.InvitationService;
import com.vietmate.member.service.MemberRuleException;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

@Service
public class InvitationServiceImpl implements InvitationService {

    /** GBR-13. */
    static final int VALID_DAYS = 7;

    private final InvitationRepository invitationRepository;
    private final TripMemberRepository memberRepository;
    private final TripCriteriaRepository criteriaRepository;
    private final TripPermissionService permissionService;
    private final ItineraryService itineraryService;
    private final CurrentUserService currentUserService;
    private final UserSettingsService settingsService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final CompanionReviewRepository reviewRepository;
    private com.vietmate.itinerary.repository.TripRepository tripRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTripRepository(com.vietmate.itinerary.repository.TripRepository tripRepository) {
        this.tripRepository = tripRepository;
    }

    public InvitationServiceImpl(InvitationRepository invitationRepository, TripMemberRepository memberRepository,
                                 TripCriteriaRepository criteriaRepository, TripPermissionService permissionService,
                                 ItineraryService itineraryService, CurrentUserService currentUserService,
                                 UserSettingsService settingsService, NotificationService notificationService,
                                 EmailService emailService, CompanionReviewRepository reviewRepository) {
        this.reviewRepository = reviewRepository;
        this.invitationRepository = invitationRepository;
        this.memberRepository = memberRepository;
        this.criteriaRepository = criteriaRepository;
        this.permissionService = permissionService;
        this.itineraryService = itineraryService;
        this.currentUserService = currentUserService;
        this.settingsService = settingsService;
        this.notificationService = notificationService;
        this.emailService = emailService;
    }

    @Override
    @Transactional
    public void invite(Long tripId, Long ownerId, String target, String message, String baseUrl) {
        permissionService.requireOwner(tripId, ownerId);
        TripBrief trip = itineraryService.brief(tripId);
        requireNotStarted(trip);
        String value = target == null ? "" : target.trim();
        if (value.isEmpty()) {
            throw new MemberRuleException("Hãy nhập tên tài khoản hoặc email của người cần mời.");
        }
        boolean byEmail = value.contains("@");
        Optional<UserBrief> user = byEmail ? currentUserService.findByEmail(value) : currentUserService.findByUsername(value);
        if (!byEmail && user.isEmpty()) {
            throw new MemberRuleException("Không tìm thấy tên tài khoản này.");
        }
        Invitation i = newInvitation(tripId, ownerId, byEmail ? InvitationType.EMAIL : InvitationType.USER);
        // DEF-68: normalize line breaks (\r\n -> \n) and check 500-char limit cleanly before saving
        String cleanMessage = message == null ? null : message.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (cleanMessage != null && cleanMessage.length() > 500) {
            throw new MemberRuleException("Lời nhắn mời tối đa 500 ký tự.");
        }
        i.setMessage(cleanMessage == null || cleanMessage.isEmpty() ? null : cleanMessage);
        if (user.isPresent()) {
            Long inviteeId = user.get().id();
            if (permissionService.isActiveMember(tripId, inviteeId)) {
                throw new MemberRuleException("Người này đã là thành viên của chuyến đi.");
            }
            if (invitationRepository.existsByTripIdAndInviteeIdAndStatus(tripId, inviteeId, InvitationStatus.PENDING)) {
                throw new MemberRuleException("Người này đang có lời mời chưa trả lời.");
            }
            checkInvitePermission(inviteeId, ownerId);
            i.setInviteeId(inviteeId);
        } else if (invitationRepository.existsByTripIdAndInviteeEmailIgnoreCaseAndStatus(tripId, value, InvitationStatus.PENDING)) {
            throw new MemberRuleException("Email này đang có lời mời chưa trả lời.");
        }
        String token = null;
        if (byEmail) {
            token = TokenUtil.generateRandomToken();
            i.setInviteeEmail(value.toLowerCase());
            i.setTokenHash(TokenUtil.sha256Hex(token));
        }
        invitationRepository.save(i);
        String inviter = currentUserService.brief(ownerId).fullName();
        user.ifPresent(u -> notificationService.notify(u.id(), NotificationType.INVITATION, "Lời mời tham gia chuyến đi",
                inviter + " mời bạn tham gia chuyến \"" + trip.title() + "\".", "/invitations"));
        if (byEmail) {
            String link = (baseUrl == null ? "" : baseUrl) + "/invitations/" + token;
            emailService.send(value, "Lời mời tham gia chuyến đi " + trip.title(),
                    inviter + " mời bạn tham gia chuyến \"" + trip.title() + "\" trên VietMate.\n"
                            + (i.getMessage() == null ? "" : "Lời nhắn: " + i.getMessage() + "\n")
                            + "Mở liên kết sau trong " + VALID_DAYS + " ngày để trả lời: " + link);
        }
    }

    @Override
    @Transactional
    public String createLink(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        requireNotStarted(itineraryService.brief(tripId));
        String token = TokenUtil.generateRandomToken();
        Invitation i = newInvitation(tripId, ownerId, InvitationType.LINK);
        i.setTokenHash(TokenUtil.sha256Hex(token));
        invitationRepository.save(i);
        return token;
    }

    @Override
    @Transactional
    public void withdraw(Long tripId, Long invitationId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        Invitation i = invitationRepository.findById(invitationId)
                .filter(x -> x.getTripId().equals(tripId))
                .orElseThrow(() -> new NoSuchElementException("Invitation " + invitationId));
        if (i.getStatus() != InvitationStatus.PENDING) {
            throw new MemberRuleException("Lời mời này đã được trả lời hoặc không còn hiệu lực.");
        }
        i.setStatus(i.getType() == InvitationType.LINK ? InvitationStatus.REVOKED : InvitationStatus.CANCELLED);
        i.setRespondedAt(LocalDateTime.now());
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvitationView> pendingOfTrip(Long tripId, Long ownerId) {
        permissionService.requireOwner(tripId, ownerId);
        return invitationRepository.findByTripIdAndStatusOrderByIdDesc(tripId, InvitationStatus.PENDING).stream()
                .map(this::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvitationView> pendingForUser(Long userId) {
        UserBrief me = currentUserService.brief(userId);
        return invitationRepository.findForInvitee(userId, me.email(), InvitationStatus.PENDING).stream()
                .map(this::toView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public InvitationView viewByToken(String token) {
        return toView(byToken(token));
    }

    @Override
    @Transactional
    public Long accept(Long invitationId, Long userId) {
        Invitation i = addressedTo(invitationId, userId);
        join(i, userId);
        return i.getTripId();
    }

    @Override
    @Transactional
    public void decline(Long invitationId, Long userId) {
        Invitation i = addressedTo(invitationId, userId);
        respond(i, InvitationStatus.DECLINED);
        notifyOwner(i, userId, "từ chối lời mời vào");
    }

    @Override
    @Transactional
    public Long acceptByToken(String token, Long userId) {
        Invitation i = byToken(token);
        requireTokenFor(i, userId);
        join(i, userId);
        return i.getTripId();
    }

    @Override
    @Transactional
    public void declineByToken(String token, Long userId) {
        Invitation i = byToken(token);
        requireTokenFor(i, userId);
        if (i.getType() == InvitationType.LINK) {
            return;   // a join link stays valid for the others; not joining changes nothing
        }
        respond(i, InvitationStatus.DECLINED);
        notifyOwner(i, userId, "từ chối lời mời vào");
    }

    // ---- helpers ----

    private Invitation newInvitation(Long tripId, Long ownerId, InvitationType type) {
        Invitation i = new Invitation();
        i.setTripId(tripId);
        i.setInviterId(ownerId);
        i.setType(type);
        i.setExpiresAt(LocalDateTime.now().plusDays(VALID_DAYS));
        return i;
    }

    private void checkInvitePermission(Long inviteeId, Long ownerId) {
        InvitePermission p = settingsService.settingsOf(inviteeId).getInvitePermission();
        boolean allowed = switch (p) {
            case EVERYONE -> true;
            case NOBODY -> false;
            case TRIP_MEMBERS -> memberRepository.shareActiveTrip(inviteeId, ownerId);
        };
        if (!allowed) {
            throw new MemberRuleException("Người này không nhận lời mời từ bạn (cài đặt quyền riêng tư).");
        }
    }

    private Invitation byToken(String token) {
        return invitationRepository.findByTokenHash(TokenUtil.sha256Hex(token == null ? "" : token.trim()))
                .orElseThrow(() -> new NoSuchElementException("Invitation token"));
    }

    private Invitation addressedTo(Long invitationId, Long userId) {
        Invitation i = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new NoSuchElementException("Invitation " + invitationId));
        boolean mine = userId.equals(i.getInviteeId())
                || (i.getInviteeEmail() != null && i.getInviteeEmail().equalsIgnoreCase(currentUserService.brief(userId).email()));
        if (!mine) {
            throw new AccessDeniedException("Invitation " + invitationId + " is for someone else");
        }
        return i;
    }

    /** An email invitation can only be answered by the account of that address; a join link by any account. */
    private void requireTokenFor(Invitation i, Long userId) {
        if (i.getType() != InvitationType.LINK
                && !i.getInviteeEmail().equalsIgnoreCase(currentUserService.brief(userId).email())) {
            throw new MemberRuleException("Lời mời này gửi tới email khác. Hãy đăng nhập đúng tài khoản được mời.");
        }
    }

    private void requireUsable(Invitation i) {
        if (i.getStatus() == InvitationStatus.PENDING && i.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new MemberRuleException("Lời mời hoặc liên kết này đã hết hạn.");
        }
        if (i.getStatus() != InvitationStatus.PENDING) {
            throw new MemberRuleException("Lời mời hoặc liên kết này không còn hiệu lực.");
        }
    }

    /** UC104 step 2: an itinerary without travel dates can still invite members; a started or ended trip cannot. */
    private void requireNotStarted(TripBrief trip) {
        if (trip.started(LocalDate.now())) {
            throw new MemberRuleException("Chuyến đi đã bắt đầu hoặc kết thúc, không thể nhận thêm thành viên.");
        }
    }

    private void join(Invitation i, Long userId) {
        requireUsable(i);
        Long tripId = i.getTripId();
        // DEF-63: serialize concurrent joins on the same trip before counting active members / slots
        if (tripRepository != null) {
            tripRepository.findByIdForUpdate(tripId);
        }
        if (permissionService.isActiveMember(tripId, userId)) {
            if (i.getType() != InvitationType.LINK) {
                respond(i, InvitationStatus.ACCEPTED);
            }
            return;
        }
        TripBrief trip = itineraryService.brief(tripId);
        requireNotStarted(trip);
        Optional<TripMember> old = memberRepository.findByTripIdAndUserId(tripId, userId);
        if (i.getType() == InvitationType.LINK && old.isPresent() && old.get().getStatus() == MemberStatus.REMOVED) {
            throw new MemberRuleException("Bạn đã bị mời khỏi chuyến đi này nên không thể tham gia bằng liên kết.");
        }
        takePlace(trip);
        permissionService.addMember(tripId, userId);
        itineraryService.promoteToTrip(tripId);
        if (i.getType() != InvitationType.LINK) {
            respond(i, InvitationStatus.ACCEPTED);
        }
        notifyOwner(i, userId, "tham gia");
    }

    /** A trip with criteria counts its open places (DR-15); otherwise the party size is the limit (GBR-13). */
    private void takePlace(TripBrief trip) {
        Optional<TripCriteria> criteria = criteriaRepository.findByTripId(trip.id());
        if (criteria.isPresent()) {
            int left = criteria.get().getOpenSlots();
            if (criteriaRepository.takeSlot(trip.id()) == 0) {
                throw new MemberRuleException("Chuyến đi đã đủ người.");
            }
            if (left <= 1) {
                itineraryService.takeOffPublicList(trip.id());   // DR-12
            }
        } else if (memberRepository.countActiveForUpdate(trip.id()) >= trip.partySize()) {
            throw new MemberRuleException("Chuyến đi đã đủ người. Chủ chuyến cần tăng số người của chuyến.");
        }
    }

    private void respond(Invitation i, InvitationStatus status) {
        requireUsable(i);
        i.setStatus(status);
        i.setRespondedAt(LocalDateTime.now());
    }

    private void notifyOwner(Invitation i, Long userId, String verb) {
        TripBrief trip = itineraryService.brief(i.getTripId());
        notificationService.notify(i.getInviterId(), NotificationType.INVITATION, "Phản hồi lời mời",
                currentUserService.brief(userId).fullName() + " đã " + verb + " chuyến \"" + trip.title() + "\".",
                "/trips/" + trip.id() + "/members");
    }

    private InvitationView toView(Invitation i) {
        TripBrief trip = itineraryService.brief(i.getTripId());
        String invitee = switch (i.getType()) {
            case LINK -> "Liên kết tham gia";
            case EMAIL -> i.getInviteeEmail();
            case USER -> currentUserService.brief(i.getInviteeId()).fullName();
        };
        boolean usable = i.getStatus() == InvitationStatus.PENDING && !i.getExpiresAt().isBefore(LocalDateTime.now())
                && !trip.started(LocalDate.now());
        // UC020 step 2: the Trip Owner and the trip as the invited person sees them before answering
        UserBrief o = currentUserService.brief(trip.ownerId());
        InvitationView.Owner owner = new InvitationView.Owner(o.id(), o.fullName(), o.avatarUrl(), o.verified(),
                reviewRepository.getAverageRatingForUser(o.id()));
        TripPreview preview = itineraryService.preview(trip.id());
        return new InvitationView(i.getId(), trip.id(), trip.title(), trip.destination(), trip.startDate(), trip.endDate(),
                currentUserService.brief(i.getInviterId()).fullName(), i.getType(), invitee, i.getMessage(),
                i.getExpiresAt(), i.getStatus(), usable, owner, trip.durationLabel(),
                (int) permissionService.activeMemberCount(trip.id()), trip.partySize(),
                preview == null ? null : preview.budgetMin(), preview == null ? null : preview.budgetMax(),
                preview == null ? List.of() : preview.dayLines());
    }
}
