package com.vietmate.expense.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.expense.dto.ExpenseFilter;
import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.entity.*;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.repository.TripMemberLookup;
import com.vietmate.expense.service.ExpenseBookLock;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseService;

import static com.vietmate.expense.service.ExpenseMessages.*;
import com.vietmate.expense.service.DebtCalculator;
import com.vietmate.expense.service.DebtCalculator.ExpenseLine;
import com.vietmate.expense.service.DebtCalculator.PaymentLine;
import com.vietmate.expense.service.DebtCalculator.Totals;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * TODO(Bắc): the trip title and the member list are read with TripRepository / TripMemberLookup until the
 * itinerary and member modules offer read services. TODO(Long): names come from UserRepository.
 */
@Service
public class ExpenseServiceImpl implements ExpenseService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final ExpenseRepository expenseRepository;
    private final SettlementRepository paymentRepository;
    private final TripMemberLookup memberLookup;
    private final TripRepository tripRepository;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public ExpenseServiceImpl(ExpenseRepository expenseRepository, SettlementRepository paymentRepository,
                              TripMemberLookup memberLookup, TripRepository tripRepository,
                              TripPermissionService permissionService, UserRepository userRepository,
                              NotificationService notificationService) {
        this.expenseRepository = expenseRepository;
        this.paymentRepository = paymentRepository;
        this.memberLookup = memberLookup;
        this.tripRepository = tripRepository;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    // ------------------------------------------------------------------ overview

    @Override
    @Transactional(readOnly = true)
    public ExpenseOverview overview(Long tripId, Long userId, ExpenseFilter filter) {
        if (filter == null) {
            filter = ExpenseFilter.none();
        }
        boolean activeViewer = permissionService.isActiveMember(tripId, userId);
        Trip trip = tripRepository.findById(tripId).orElseThrow(() -> new NotFoundException("Trip " + tripId));
        List<Expense> expenses = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId);
        List<Settlement> payments = paymentRepository.findByTripIdOrderBySentAtDesc(tripId);
        List<TripMember> people = memberLookup.findAllOfTrip(tripId);

        Set<Long> ids = new HashSet<>();
        people.forEach(m -> ids.add(m.getUserId()));
        expenses.forEach(e -> {
            ids.add(e.getPayerId());
            if (e.getCreatedBy() != null) {
                ids.add(e.getCreatedBy());
            }
            e.getShares().forEach(s -> ids.add(s.getUserId()));
        });
        payments.forEach(p -> {
            ids.add(p.getDebtorId());
            ids.add(p.getCreditorId());
        });
        Map<Long, String> names = userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getFullName, (a, b) -> a));
        Set<Long> active = people.stream().filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .map(TripMember::getUserId).collect(Collectors.toSet());

        Map<ExpenseCategory, Long> byCategory = new EnumMap<>(ExpenseCategory.class);
        long total = 0;
        long openTotal = 0;
        int openCount = 0;
        Set<Long> rounds = new HashSet<>();
        for (Expense e : expenses) {
            long amount = e.getAmount().longValueExact();
            total += amount;
            byCategory.merge(e.getCategory(), amount, Long::sum);
            if (e.getSplitId() == null) {
                openTotal += amount;
                openCount++;
            } else {
                rounds.add(e.getSplitId());
            }
        }

        // DEF-64: someone who left or was removed keeps this page only while they owe, are owed or wait for a transfer
        boolean leftTrip = !activeViewer;
        if (leftTrip) {
            boolean pending = payments.stream().anyMatch(p -> p.getStatus() == PaymentStatus.PENDING
                    && (userId.equals(p.getDebtorId()) || userId.equals(p.getCreditorId())));
            long balance = ExpenseLedger.balances(expenses, payments).getOrDefault(userId, 0L);
            if (balance == 0 && !pending) {
                throw new AccessDeniedException("Not a member of trip " + tripId);
            }
        }
        boolean owner = !leftTrip && permissionService.isOwner(tripId, userId);
        boolean locked = ExpenseBookLock.locked(trip, today());                            // DR-24, final round

        final ExpenseFilter f = filter;
        List<Expense> matched = expenses.stream().filter(e -> matches(e, f)).toList();
        long matchedTotal = matched.stream().mapToLong(e -> e.getAmount().longValueExact()).sum();
        int totalPages = Math.max(1, (matched.size() + ExpenseFilter.PAGE_SIZE - 1) / ExpenseFilter.PAGE_SIZE);
        int page = Math.min(Math.max(1, filter.page()), totalPages);
        List<ExpenseOverview.Row> rows = leftTrip ? List.of() : matched.stream()
                .skip((long) (page - 1) * ExpenseFilter.PAGE_SIZE).limit(ExpenseFilter.PAGE_SIZE)
                .map(e -> ExpenseLedger.row(e, names, e.getSplitId() != null,    // BR-43
                        !locked && e.getSplitId() == null && (owner || userId.equals(e.getCreatedBy()))))   // GBR-02
                .toList();
        ExpenseOverview.Paging paging = new ExpenseOverview.Paging(filter, page, totalPages, matched.size(), matchedTotal);

        Map<Long, Totals> totals = ExpenseLedger.totals(expenses, payments);
        people.forEach(m -> totals.putIfAbsent(m.getUserId(), new Totals(0, 0, 0, 0)));
        List<ExpenseOverview.Balance> balances = totals.entrySet().stream()
                .map(en -> new ExpenseOverview.Balance(en.getKey(), name(names, en.getKey()), en.getValue().paid(),
                        en.getValue().owed(), en.getValue().sent(), en.getValue().received(), en.getValue().balance(),
                        !active.contains(en.getKey())))
                .filter(b -> !b.left() || b.balance() != 0 || b.paid() != 0 || b.owed() != 0)
                .sorted(Comparator.comparing(ExpenseOverview.Balance::left).thenComparing(ExpenseOverview.Balance::name))
                .toList();

        Map<Long, Long> balanceMap = new LinkedHashMap<>();
        totals.forEach((user, t) -> balanceMap.put(user, t.balance()));
        List<ExpenseOverview.Suggestion> suggestions = DebtCalculator.transfers(balanceMap).stream()
                .map(t -> new ExpenseOverview.Suggestion(t.from(), name(names, t.from()), t.to(), name(names, t.to()), t.amount()))
                .toList();

        List<ExpenseOverview.Payment> paymentRows = payments.stream()
                .map(p -> new ExpenseOverview.Payment(p.getId(), p.getDebtorId(), name(names, p.getDebtorId()),
                        p.getCreditorId(), name(names, p.getCreditorId()), p.getAmount().longValueExact(), p.getStatus(),
                        p.getSentAt(), p.getConfirmedAt()))
                .toList();

        List<ExpenseOverview.Person> members = people.stream()
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .map(m -> new ExpenseOverview.Person(m.getUserId(), name(names, m.getUserId())))
                .toList();

        long myBalance = balanceMap.getOrDefault(userId, 0L);
        boolean settled = balanceMap.values().stream().allMatch(b -> b == 0);
        LocalDate finalUntil = locked ? null : ExpenseBookLock.finalCloseUntil(trip);
        return new ExpenseOverview(tripId, trip.getTitle(), userId, owner, owner && !locked, !locked && !leftTrip, finalUntil, locked,
                total, byCategory, rows, balances, suggestions, paymentRows, members, myBalance, settled,
                expenses.size(), openTotal, openCount, rounds.size(), paging, leftTrip);
    }

    /** Filters of the list (all must match). */
    private static boolean matches(Expense e, ExpenseFilter f) {
        if (f.category() != null && e.getCategory() != f.category()) {
            return false;
        }
        if (f.payerId() != null && !f.payerId().equals(e.getPayerId())) {
            return false;
        }
        if (f.memberId() != null && e.getShares().stream().noneMatch(s -> f.memberId().equals(s.getUserId()))) {
            return false;
        }
        if ("open".equals(f.round()) && e.getSplitId() != null) {
            return false;
        }
        if ("closed".equals(f.round()) && e.getSplitId() == null) {
            return false;
        }
        String q = f.query();
        return q.isEmpty() || (e.getDescription() != null
                && e.getDescription().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)));
    }

    // ------------------------------------------------------------------ expenses (every ACTIVE member, UC114 – UC116)

    @Override
    @Transactional
    public Long add(Long tripId, Long userId, ExpenseForm form) {
        permissionService.requireMember(tripId, userId);
        requireNotCompleted(tripId);
        Expense expense = new Expense();
        expense.setTripId(tripId);
        expense.setCreatedBy(userId);
        fill(expense, tripId, form);
        Long id = expenseRepository.save(expense).getId();
        notifyShares(expense, userId, "Khoản chi mới");
        return id;
    }

    @Override
    @Transactional(readOnly = true)
    public ExpenseForm editForm(Long tripId, Long expenseId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Expense e = expense(tripId, expenseId);
        requireCreatorOrOwner(e, userId);
        requireNotLocked(e);
        ExpenseForm form = new ExpenseForm();
        form.setDescription(e.getDescription());
        form.setAmount(e.getAmount());
        form.setCategory(e.getCategory());
        form.setExpenseDate(e.getExpenseDate());
        form.setPayerId(e.getPayerId());
        form.setSplitType(e.getSplitType());
        form.setParticipantIds(e.getShares().stream().map(ExpenseShare::getUserId).collect(Collectors.toCollection(ArrayList::new)));
        Map<Long, BigDecimal> custom = new HashMap<>();
        e.getShares().forEach(s -> custom.put(s.getUserId(), s.getShareAmount()));
        form.setCustomAmounts(custom);
        return form;
    }

    @Override
    @Transactional
    public void update(Long tripId, Long expenseId, Long userId, ExpenseForm form) {
        permissionService.requireMember(tripId, userId);
        expenseRepository.lockOne(expenseId);
        Expense e = expense(tripId, expenseId);
        requireCreatorOrOwner(e, userId);
        requireNotCompleted(tripId);
        requireNotLocked(e);
        fill(e, tripId, form);
        expenseRepository.save(e);
        notifyShares(e, userId, "Khoản chi đã được sửa");
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long expenseId, Long userId) {
        permissionService.requireMember(tripId, userId);
        expenseRepository.lockOne(expenseId);
        Expense e = expense(tripId, expenseId);
        requireCreatorOrOwner(e, userId);
        requireNotCompleted(tripId);
        requireNotLocked(e);
        expenseRepository.delete(e);
    }

    /** Copies the form into the expense and computes the shares; payer and participants must be ACTIVE members. */
    private void fill(Expense expense, Long tripId, ExpenseForm form) {
        long amount = wholeDong(form.getAmount(), "Số tiền");
        if (amount <= 0) {
            throw new ExpenseRuleException(MSG04_AMOUNT);
        }
        if (!permissionService.isActiveMember(tripId, form.getPayerId())) {
            throw new ExpenseRuleException("Người trả tiền phải là thành viên đang tham gia chuyến đi.");
        }
        List<Long> participants = form.getParticipantIds() == null ? List.of()
                : form.getParticipantIds().stream().filter(Objects::nonNull).distinct().sorted().toList();
        if (participants.isEmpty()) {
            throw new ExpenseRuleException("Chọn ít nhất một người cùng chịu khoản chi.");
        }
        for (Long p : participants) {
            if (!permissionService.isActiveMember(tripId, p)) {
                throw new ExpenseRuleException("Chỉ chia khoản chi cho thành viên đang tham gia chuyến đi.");
            }
        }

        Map<Long, Long> parts;
        if (form.getSplitType() == SplitType.CUSTOM) {
            parts = new LinkedHashMap<>();
            long sum = 0;
            for (Long p : participants) {
                BigDecimal value = form.getCustomAmounts() == null ? null : form.getCustomAmounts().get(p);
                long part = value == null ? 0 : wholeDong(value, "Phần tiền");
                if (part < 0) {
                    throw new ExpenseRuleException("Phần tiền của mỗi người không được âm.");
                }
                parts.put(p, part);
                sum += part;
            }
            if (sum != amount) {
                throw new ExpenseRuleException(msg100SharesTotal(amount));
            }
        } else {
            parts = DebtCalculator.splitEqually(amount, participants, form.getPayerId());
        }

        expense.setDescription(form.getDescription().trim());
        expense.setAmount(BigDecimal.valueOf(amount));
        expense.setCategory(form.getCategory() == null ? ExpenseCategory.OTHER : form.getCategory());
        expense.setSplitType(form.getSplitType() == null ? SplitType.EQUAL : form.getSplitType());
        expense.setExpenseDate(form.getExpenseDate());
        expense.setPayerId(form.getPayerId());
        expense.replaceShares(parts.entrySet().stream()
                .map(en -> new ExpenseShare(en.getKey(), BigDecimal.valueOf(en.getValue()))).toList());
    }

    /** DR-24: the expenses of a COMPLETED trip cannot be changed after its final round (settling the debts is still allowed). */
    private void requireNotCompleted(Long tripId) {
        tripRepository.findById(tripId).filter(t -> ExpenseBookLock.locked(t, today())).ifPresent(t -> {
            throw new ExpenseRuleException(MSG102_COMPLETED);
        });
    }

    /** GBR-02: the member who recorded the expense and the Trip Owner may change it; anybody else gets MSG07 (403). */
    private void requireCreatorOrOwner(Expense e, Long userId) {
        if (!userId.equals(e.getCreatedBy()) && !permissionService.isOwner(e.getTripId(), userId)) {
            throw new AccessDeniedException("Not the recorder of expense " + e.getId() + " nor the Trip Owner");
        }
    }

    private static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** BR-43: an expense of a closed split round cannot be changed (MSG101); open expenses can. */
    private void requireNotLocked(Expense e) {
        if (e.getSplitId() != null) {
            throw new ExpenseRuleException(MSG101_CLOSED);
        }
    }

    private Expense expense(Long tripId, Long expenseId) {
        return expenseRepository.findByIdAndTripId(expenseId, tripId)
                .orElseThrow(() -> new NotFoundException("Expense " + expenseId));
    }

    private static long wholeDong(BigDecimal value, String field) {
        if (value == null) {
            throw new ExpenseRuleException(field + " không được để trống.");
        }
        if (value.stripTrailingZeros().scale() > 0) {
            throw new ExpenseRuleException(field + " phải là số nguyên (đồng).");
        }
        if (value.compareTo(BigDecimal.valueOf(999_999_999_999L)) > 0) {
            throw new ExpenseRuleException(field + " quá lớn.");
        }
        return value.longValue();
    }

    /**
     * UC114 step 7, UC115: the payer and the people who share the expense are told (by their expense notification
     * setting, UC015), except {@code actorId} who made the change.
     */
    private void notifyShares(Expense e, Long actorId, String title) {
        List<Long> people = java.util.stream.Stream.concat(java.util.stream.Stream.of(e.getPayerId()),
                        e.getShares().stream().map(ExpenseShare::getUserId))
                .distinct().filter(id -> !id.equals(actorId)).toList();
        if (!people.isEmpty()) {
            notificationService.notifyAll(people, NotificationType.EXPENSE, title,
                    "\"" + e.getDescription() + "\" " + money(e.getAmount().longValueExact()) + " – xem phần của bạn trong sổ chi tiêu.",
                    expensesLink(e.getTripId()));
        }
    }

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Một thành viên");
    }

    private static String expensesLink(Long tripId) {
        return "/trips/" + tripId + "/group/expenses";
    }

    private static String name(Map<Long, String> names, Long userId) {
        return ExpenseLedger.name(names, userId);
    }
}
