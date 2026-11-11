package com.vietmate.groupplan.service.impl;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.PollForm;
import com.vietmate.groupplan.dto.PollViews;
import com.vietmate.groupplan.entity.Poll;
import com.vietmate.groupplan.entity.PollOption;
import com.vietmate.groupplan.entity.PollVote;
import com.vietmate.groupplan.repository.PollRepository;
import com.vietmate.groupplan.repository.PollVoteRepository;
import com.vietmate.groupplan.service.PollRuleException;
import com.vietmate.groupplan.service.PollService;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.dto.UserBrief;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Group polls (SCR-28, UC071 – UC076). Owner: Tỉnh.
 * Permissions are checked here, not only by hiding buttons: ACTIVE member for everything (DR-33),
 * creator or Trip Owner to edit, close and delete (GBR-02).
 */
@Service
public class PollServiceImpl implements PollService {

    private static final Logger log = LoggerFactory.getLogger(PollServiceImpl.class);

    static final int MAX_QUESTION = 300;
    static final int MAX_OPTION = 200;
    static final int MAX_OPTIONS = 20;

    // Messages (R3 V.2). The common codes keep their SRS wording; the poll rules are DR-32 / DR-33.
    public static final String MSG02_QUESTION_REQUIRED = "Vui lòng nhập câu hỏi bình chọn.";
    public static final String MSG03_QUESTION_TOO_LONG = "Câu hỏi tối đa " + MAX_QUESTION + " ký tự.";
    public static final String MSG03_OPTION_TOO_LONG = "Mỗi lựa chọn tối đa " + MAX_OPTION + " ký tự.";
    public static final String MSG07_NOT_ALLOWED = "Bạn không có quyền thực hiện thao tác này.";
    public static final String DR33_TWO_OPTIONS = "Bình chọn cần ít nhất 2 lựa chọn.";
    public static final String DR33_TOO_MANY_OPTIONS = "Bình chọn có tối đa " + MAX_OPTIONS + " lựa chọn.";
    public static final String DR33_DUPLICATE_OPTIONS = "Các lựa chọn không được trùng nhau.";
    public static final String DR33_CLOSED = "Bình chọn đã đóng, không nhận thêm phiếu.";
    public static final String DR33_WRONG_OPTION = "Lựa chọn không thuộc bình chọn này.";
    public static final String UC073_HAS_VOTES = "Bình chọn đã có người bỏ phiếu nên không thể sửa.";
    public static final String UC073_CLOSED = "Bình chọn đã đóng nên không thể sửa.";
    public static final String UC074_ALREADY_CLOSED = "Bình chọn này đã được đóng.";

    private final PollRepository pollRepository;
    private final PollVoteRepository voteRepository;
    private final TripPermissionService permissionService;
    private final TripMemberService memberService;
    private final CurrentUserService currentUserService;
    private final ItineraryService itineraryService;
    private final NotificationService notificationService;
    private final Clock clock;

    @Autowired
    public PollServiceImpl(PollRepository pollRepository, PollVoteRepository voteRepository,
                           TripPermissionService permissionService, TripMemberService memberService,
                           CurrentUserService currentUserService, ItineraryService itineraryService,
                           NotificationService notificationService, Optional<Clock> clock) {
        this.pollRepository = pollRepository;
        this.voteRepository = voteRepository;
        this.permissionService = permissionService;
        this.memberService = memberService;
        this.currentUserService = currentUserService;
        this.itineraryService = itineraryService;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    // ------------------------------------------------------------------ UC071 view

    @Override
    @Transactional(readOnly = true)
    public PollViews.Page page(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        boolean owner = permissionService.isOwner(tripId, userId);
        List<Poll> polls = pollRepository.findByTripIdOrderByCreatedAtDescIdDesc(tripId);

        Map<Long, List<PollVote>> votesByPoll = polls.isEmpty() ? Map.of()
                : voteRepository.findByPollIdIn(polls.stream().map(Poll::getId).toList()).stream()
                .collect(Collectors.groupingBy(PollVote::getPollId));
        Map<Long, String> names = new HashMap<>();
        Function<Long, String> nameOf = id -> names.computeIfAbsent(id, this::name);

        List<PollViews.Item> items = new ArrayList<>();
        for (Poll p : polls) {
            List<PollVote> votes = votesByPoll.getOrDefault(p.getId(), List.of());
            Map<Long, Long> counts = votes.stream().collect(Collectors.groupingBy(PollVote::getPollOptionId, Collectors.counting()));
            long total = votes.size();
            long best = counts.values().stream().mapToLong(Long::longValue).max().orElse(0);
            Long mine = votes.stream().filter(v -> v.getUserId().equals(userId)).map(PollVote::getPollOptionId)
                    .findFirst().orElse(null);
            List<PollViews.Choice> choices = p.getOptions().stream().map(o -> {
                long n = counts.getOrDefault(o.getId(), 0L);
                int percent = total == 0 ? 0 : (int) Math.round(n * 100.0 / total);
                return new PollViews.Choice(o.getId(), o.getOptionText(), n, percent, o.getId().equals(mine), n > 0 && n == best);
            }).toList();
            boolean canManage = owner || p.getCreatorId().equals(userId);
            items.add(new PollViews.Item(p.getId(), p.getQuestion(), p.getStatus(), p.getCreatorId(), nameOf.apply(p.getCreatorId()),
                    p.getCreatedAt(), p.getClosedAt(), total, mine, canManage, canManage && p.isOpen() && total == 0, choices));
        }
        return new PollViews.Page(tripId, tripTitle(tripId), userId, items);
    }

    // ------------------------------------------------------------------ UC072 create

    @Override
    @Transactional
    public Long create(Long tripId, Long userId, PollForm form) {
        permissionService.requireMember(tripId, userId);
        String question = checkQuestion(form);
        List<String> options = checkOptions(form);

        Poll poll = new Poll(tripId, userId, question);
        poll.replaceOptions(options);
        Long id = pollRepository.save(poll).getId();
        notifyMembers(tripId, userId, question);
        return id;
    }

    // ------------------------------------------------------------------ UC073 edit

    @Override
    @Transactional(readOnly = true)
    public PollForm editForm(Long tripId, Long pollId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Poll poll = pollRepository.findById(pollId).filter(p -> p.getTripId().equals(tripId))
                .orElseThrow(() -> new NotFoundException("Poll " + pollId));
        checkEditable(tripId, poll, userId);
        return new PollForm(poll.getQuestion(), poll.getOptions().stream().map(PollOption::getOptionText).toList());
    }

    @Override
    @Transactional
    public void update(Long tripId, Long pollId, Long userId, PollForm form) {
        permissionService.requireMember(tripId, userId);
        Poll poll = lock(tripId, pollId);
        checkEditable(tripId, poll, userId);
        String question = checkQuestion(form);
        List<String> options = checkOptions(form);
        poll.setQuestion(question);
        poll.replaceOptions(options);
        pollRepository.save(poll);
    }

    // ------------------------------------------------------------------ UC074 close, UC075 delete

    @Override
    @Transactional
    public void close(Long tripId, Long pollId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Poll poll = lock(tripId, pollId);
        requireManager(tripId, poll, userId);
        if (!poll.isOpen()) {
            throw new PollRuleException(UC074_ALREADY_CLOSED);
        }
        poll.close(LocalDateTime.now(clock));
        pollRepository.save(poll);
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long pollId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Poll poll = lock(tripId, pollId);
        requireManager(tripId, poll, userId);
        pollRepository.delete(poll);   // choices by cascade, votes by ON DELETE CASCADE
        log.info("User {} deleted poll {} of trip {}", userId, pollId, tripId);
    }

    // ------------------------------------------------------------------ UC076 vote

    @Override
    @Transactional
    public void vote(Long tripId, Long pollId, Long optionId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Poll poll = lock(tripId, pollId);   // votes of one poll one after the other: never two rows per member
        if (!poll.isOpen()) {
            throw new PollRuleException(DR33_CLOSED);
        }
        boolean ofThisPoll = optionId != null && poll.getOptions().stream().anyMatch(o -> optionId.equals(o.getId()));
        if (!ofThisPoll) {
            throw new PollRuleException(DR33_WRONG_OPTION);
        }
        Optional<PollVote> existing = voteRepository.findByPollIdAndUserId(pollId, userId);
        if (existing.isPresent()) {
            PollVote vote = existing.get();
            if (!optionId.equals(vote.getPollOptionId())) {
                vote.setPollOptionId(optionId);
                voteRepository.save(vote);
            }
        } else {
            voteRepository.save(new PollVote(pollId, optionId, userId));
        }
    }

    // ------------------------------------------------------------------ helpers

    private Poll lock(Long tripId, Long pollId) {
        return pollRepository.findForUpdate(pollId, tripId).orElseThrow(() -> new NotFoundException("Poll " + pollId));
    }

    /** GBR-02: the creator of the poll or the Trip Owner. */
    private void requireManager(Long tripId, Poll poll, Long userId) {
        if (!poll.getCreatorId().equals(userId) && !permissionService.isOwner(tripId, userId)) {
            throw new PollRuleException(MSG07_NOT_ALLOWED);
        }
    }

    private void checkEditable(Long tripId, Poll poll, Long userId) {
        requireManager(tripId, poll, userId);
        if (!poll.isOpen()) {
            throw new PollRuleException(UC073_CLOSED);
        }
        if (voteRepository.existsByPollId(poll.getId())) {
            throw new PollRuleException(UC073_HAS_VOTES);
        }
    }

    private static String checkQuestion(PollForm form) {
        String q = form == null || form.getQuestion() == null ? "" : form.getQuestion().trim();
        if (q.isEmpty()) {
            throw new PollRuleException(MSG02_QUESTION_REQUIRED);
        }
        if (q.length() > MAX_QUESTION) {
            throw new PollRuleException(MSG03_QUESTION_TOO_LONG);
        }
        return q;
    }

    /** Trimmed, blank rows dropped; at least two, none longer than 200, no two the same (ignoring case). */
    private static List<String> checkOptions(PollForm form) {
        List<String> options = form == null || form.getOptions() == null ? List.of()
                : form.getOptions().stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty()).toList();
        if (options.size() < 2) {
            throw new PollRuleException(DR33_TWO_OPTIONS);
        }
        if (options.size() > MAX_OPTIONS) {
            throw new PollRuleException(DR33_TOO_MANY_OPTIONS);
        }
        Set<String> seen = new HashSet<>();
        for (String o : options) {
            if (o.length() > MAX_OPTION) {
                throw new PollRuleException(MSG03_OPTION_TOO_LONG);
            }
            if (!seen.add(o.toLowerCase(Locale.ROOT))) {
                throw new PollRuleException(DR33_DUPLICATE_OPTIONS);
            }
        }
        return options;
    }

    /** UC072: the other ACTIVE members hear about the new poll (their notification settings decide how). */
    private void notifyMembers(Long tripId, Long creatorId, String question) {
        List<Long> others = memberService.list(tripId, creatorId).stream()
                .map(MemberView::userId).filter(id -> !id.equals(creatorId)).toList();
        if (others.isEmpty()) {
            return;
        }
        String shortQuestion = question.length() > 120 ? question.substring(0, 117) + "..." : question;
        String content = name(creatorId) + " vừa tạo bình chọn \"" + shortQuestion + "\" trong chuyến "
                + tripTitle(tripId) + ". Hãy vào bỏ phiếu.";
        notificationService.notifyAll(others, NotificationType.POLL, "Bình chọn mới", content, "/trips/" + tripId + "/group/polls");
    }

    private String name(Long userId) {
        try {
            UserBrief u = currentUserService.brief(userId);
            return u != null && u.fullName() != null ? u.fullName() : "Thành viên";
        } catch (RuntimeException e) {
            return "Thành viên";
        }
    }

    private String tripTitle(Long tripId) {
        TripBrief t = itineraryService.brief(tripId);
        return t != null && t.title() != null ? t.title() : "Chuyến đi #" + tripId;
    }
}
