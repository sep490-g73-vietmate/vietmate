package com.vietmate.expense.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.dto.SplitDetail;
import com.vietmate.expense.dto.SplitHistory;
import com.vietmate.expense.entity.Expense;
import com.vietmate.expense.entity.ExpenseSplit;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.ExpenseSplitRepository;
import com.vietmate.expense.repository.TripMemberLookup;
import com.vietmate.expense.service.DebtCalculator;
import com.vietmate.expense.service.ExpenseBookLock;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseSplitService;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.vietmate.expense.service.ExpenseMessages.*;

/** UC165 – UC167 (see {@link ExpenseSplitService}). Owner: Tỉnh. */
@Service
public class ExpenseSplitServiceImpl implements ExpenseSplitService {

    private static final int NOTE_MAX = 255;

    private final ExpenseSplitRepository splitRepository;
    private final ExpenseRepository expenseRepository;
    private final TripRepository tripRepository;
    private final TripMemberLookup memberLookup;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    public ExpenseSplitServiceImpl(ExpenseSplitRepository splitRepository, ExpenseRepository expenseRepository,
                                   TripRepository tripRepository, TripMemberLookup memberLookup,
                                   TripPermissionService permissionService, UserRepository userRepository,
                                   NotificationService notificationService, Optional<Clock> clock) {
        this.splitRepository = splitRepository;
        this.expenseRepository = expenseRepository;
        this.tripRepository = tripRepository;
        this.memberLookup = memberLookup;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    // ------------------------------------------------------------------ UC165

    @Override
    @Transactional
    public int close(Long tripId, Long userId, String note) {
        permissionService.requireOwner(tripId, userId);                                  // BR-42 (MSG07)
        if (ExpenseBookLock.locked(trip(tripId), LocalDate.now(clock))) {
            throw new ExpenseRuleException(MSG102_COMPLETED);                             // DR-24 (final round allowed)
        }
        expenseRepository.lockOpen(tripId);                                               // nobody edits them meanwhile
        List<Expense> open = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId).stream()
                .filter(e -> e.getSplitId() == null).toList();
        if (open.isEmpty()) {
            throw new ExpenseRuleException(MSG128_NOTHING_TO_CLOSE);                      // BR-42
        }
        int roundNo = splitRepository.findTopByTripIdOrderByRoundNoDesc(tripId).map(ExpenseSplit::getRoundNo).orElse(0) + 1;
        long total = open.stream().mapToLong(e -> e.getAmount().longValueExact()).sum();

        ExpenseSplit split = new ExpenseSplit();
        split.setTripId(tripId);
        split.setRoundNo(roundNo);
        split.setNote(cleanNote(note));
        split.setTotalAmount(BigDecimal.valueOf(total));
        split.setExpenseCount(open.size());
        split.setFromDate(open.stream().map(Expense::getExpenseDate).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null));
        split.setToDate(open.stream().map(Expense::getExpenseDate).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null));
        split.setClosedBy(userId);
        split.setClosedAt(LocalDateTime.now(clock));
        Long splitId;
        try {
            splitId = splitRepository.saveAndFlush(split).getId();
        } catch (DataIntegrityViolationException e) {
            throw new ExpenseRuleException(MSG92_HANDLED);   // another owner session closed the same round number
        }
        // BR-43: locked from now on; if another transaction changed the open expenses meanwhile, roll back (MSG92)
        int changed = expenseRepository.assignToSplit(splitId, tripId, open.stream().map(Expense::getId).toList());
        if (changed != open.size()) {
            throw new ExpenseRuleException(MSG92_HANDLED);
        }

        List<Long> others = memberLookup.findAllOfTrip(tripId).stream()
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE && !m.getUserId().equals(userId))
                .map(TripMember::getUserId).toList();
        if (!others.isEmpty()) {
            notificationService.notifyAll(others, NotificationType.EXPENSE, "Đã chốt sổ đợt " + roundNo,
                    open.size() + " khoản chi, tổng " + money(total) + ". Xem phần của bạn trong lịch sử chia tiền.",
                    "/trips/" + tripId + "/group/expenses/splits/" + splitId);
        }
        return roundNo;
    }

    // ------------------------------------------------------------------ UC166

    @Override
    @Transactional
    public void reportWrong(Long tripId, Long expenseId, Long userId, String reason) {
        if (!permissionService.isActiveMember(tripId, userId)) {
            throw new AccessDeniedException("Not an active member of trip " + tripId);   // MSG07
        }
        Trip trip = trip(tripId);
        if (ExpenseBookLock.locked(trip, LocalDate.now(clock))) {
            throw new ExpenseRuleException(MSG102_COMPLETED);                             // DR-24 (final round allowed)
        }
        Expense expense = expenseRepository.findByIdAndTripId(expenseId, tripId)
                .orElseThrow(() -> new NotFoundException("Expense " + expenseId));
        if (expense.getSplitId() != null) {
            throw new ExpenseRuleException(MSG101_CLOSED);                                // BR-43
        }
        String text = reason == null ? "" : reason.trim();
        if (text.isEmpty()) {
            throw new ExpenseRuleException(MSG02_REASON);
        }
        if (text.length() > NOTE_MAX) {
            throw new ExpenseRuleException(MSG03_REASON_LENGTH);
        }
        Long ownerId = memberLookup.findAllOfTrip(tripId).stream()
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE && m.getRole() == TripRole.OWNER)
                .map(TripMember::getUserId).findFirst().orElse(null);
        if (ownerId == null || ownerId.equals(userId)) {
            return;                                                                       // nobody else to tell
        }
        String reporter = names(List.of(userId)).getOrDefault(userId, "Một thành viên");
        notificationService.notify(ownerId, NotificationType.EXPENSE, "Khoản chi bị báo sai: " + expense.getDescription(),
                reporter + ": " + text, "/trips/" + tripId + "/group/expenses/" + expenseId + "/edit");
    }

    // ------------------------------------------------------------------ UC167

    @Override
    @Transactional(readOnly = true)
    public SplitHistory history(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Trip trip = trip(tripId);
        List<ExpenseSplit> splits = splitRepository.findByTripIdOrderByRoundNoDesc(tripId);
        List<Expense> open = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId).stream()
                .filter(e -> e.getSplitId() == null).toList();
        long openTotal = open.stream().mapToLong(e -> e.getAmount().longValueExact()).sum();
        Map<Long, String> names = names(splits.stream().map(ExpenseSplit::getClosedBy).filter(Objects::nonNull).toList());
        List<SplitHistory.Round> rounds = splits.stream().map(s -> round(s, names)).toList();
        long closedTotal = rounds.stream().mapToLong(SplitHistory.Round::total).sum();
        boolean owner = permissionService.isOwner(tripId, userId);
        return new SplitHistory(tripId, trip.getTitle(), owner, owner && !open.isEmpty(), openTotal, open.size(),
                rounds, closedTotal);
    }

    // ------------------------------------------------------------------ UC167

    @Override
    @Transactional(readOnly = true)
    public SplitDetail detail(Long tripId, Long splitId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Trip trip = trip(tripId);
        ExpenseSplit split = splitRepository.findByIdAndTripId(splitId, tripId)
                .orElseThrow(() -> new NotFoundException("Expense split " + splitId));
        List<Expense> expenses = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId).stream()
                .filter(e -> splitId.equals(e.getSplitId())).toList();

        Set<Long> ids = new HashSet<>();
        if (split.getClosedBy() != null) {
            ids.add(split.getClosedBy());
        }
        expenses.forEach(e -> {
            ids.add(e.getPayerId());
            if (e.getCreatedBy() != null) {
                ids.add(e.getCreatedBy());
            }
            e.getShares().forEach(s -> ids.add(s.getUserId()));
        });
        Map<Long, String> names = names(ids);

        Map<Long, DebtCalculator.Totals> totals = ExpenseLedger.totals(expenses, List.of());
        List<SplitDetail.Member> members = totals.entrySet().stream()
                .map(en -> new SplitDetail.Member(en.getKey(), ExpenseLedger.name(names, en.getKey()),
                        en.getValue().paid(), en.getValue().owed(), en.getValue().balance()))
                .sorted(Comparator.comparingLong(SplitDetail.Member::net).thenComparing(SplitDetail.Member::name))
                .toList();
        Map<Long, Long> nets = new LinkedHashMap<>();
        totals.forEach((u, t) -> nets.put(u, t.balance()));
        List<ExpenseOverview.Suggestion> transfers = DebtCalculator.transfers(nets).stream()
                .map(t -> new ExpenseOverview.Suggestion(t.from(), ExpenseLedger.name(names, t.from()),
                        t.to(), ExpenseLedger.name(names, t.to()), t.amount()))
                .toList();
        List<ExpenseOverview.Row> rows = expenses.stream().map(e -> ExpenseLedger.row(e, names, true, false)).toList();
        return new SplitDetail(tripId, trip.getTitle(), round(split, names), members, transfers, rows);
    }

    // ------------------------------------------------------------------ helpers

    private static SplitHistory.Round round(ExpenseSplit s, Map<Long, String> names) {
        return new SplitHistory.Round(s.getId(), s.getRoundNo(), s.getNote(), s.getTotalAmount().longValueExact(),
                s.getExpenseCount(), s.getFromDate(), s.getToDate(),
                s.getClosedBy() == null ? "—" : ExpenseLedger.name(names, s.getClosedBy()), s.getClosedAt());
    }

    private Trip trip(Long tripId) {
        return tripRepository.findById(tripId).orElseThrow(() -> new NotFoundException("Trip " + tripId));
    }

    private Map<Long, String> names(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(new HashSet<>(ids)).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));
    }

    private static String cleanNote(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        String t = note.trim();
        if (t.length() > NOTE_MAX) {
            throw new ExpenseRuleException("Ghi chú tối đa " + NOTE_MAX + " ký tự.");
        }
        return t;
    }
}
