package com.vietmate.expense.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.entity.*;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.repository.TripMemberLookup;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.ExpenseService;
import com.vietmate.expense.service.SettlementCalculator;
import com.vietmate.expense.service.SettlementCalculator.ExpenseLine;
import com.vietmate.expense.service.SettlementCalculator.PaymentLine;
import com.vietmate.expense.service.SettlementCalculator.Totals;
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
    public ExpenseOverview overview(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Trip trip = tripRepository.findById(tripId).orElseThrow(() -> new NotFoundException("Trip " + tripId));
        List<Expense> expenses = expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId);
        List<Settlement> payments = paymentRepository.findByTripIdOrderBySentAtDesc(tripId);
        List<TripMember> people = memberLookup.findAllOfTrip(tripId);

        Set<Long> ids = new HashSet<>();
        people.forEach(m -> ids.add(m.getUserId()));
        expenses.forEach(e -> {
            ids.add(e.getPayerId());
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

        LocalDateTime lastConfirmed = payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.CONFIRMED && p.getConfirmedAt() != null)
                .map(Settlement::getConfirmedAt).max(Comparator.naturalOrder()).orElse(null);

        List<ExpenseOverview.Row> rows = new ArrayList<>();
        Map<ExpenseCategory, Long> byCategory = new EnumMap<>(ExpenseCategory.class);
        long total = 0;
        for (Expense e : expenses) {
            long amount = e.getAmount().longValueExact();
            total += amount;
            byCategory.merge(e.getCategory(), amount, Long::sum);
            List<ExpenseOverview.Part> parts = e.getShares().stream()
                    .map(s -> new ExpenseOverview.Part(s.getUserId(), name(names, s.getUserId()), s.getShareAmount().longValueExact()))
                    .toList();
            boolean locked = lastConfirmed != null && e.getCreatedAt() != null && e.getCreatedAt().isBefore(lastConfirmed);
            rows.add(new ExpenseOverview.Row(e.getId(), e.getDescription(), amount, e.getCategory(), e.getSplitType(),
                    e.getExpenseDate(), e.getPayerId(), name(names, e.getPayerId()), parts, locked));
        }

        Map<Long, Totals> totals = totals(expenses, payments);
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
        List<ExpenseOverview.Suggestion> suggestions = SettlementCalculator.transfers(balanceMap).stream()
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
        boolean canManage = permissionService.isOwner(tripId, userId) && trip.getStatus() != TripStatus.COMPLETED;
        return new ExpenseOverview(tripId, trip.getTitle(), userId, canManage,
                total, byCategory, rows, balances, suggestions, paymentRows, members, myBalance, settled);
    }

    // ------------------------------------------------------------------ expenses (Trip Owner)

    @Override
    @Transactional
    public Long add(Long tripId, Long userId, ExpenseForm form) {
        permissionService.requireOwner(tripId, userId);
        requireNotCompleted(tripId);
        Expense expense = new Expense();
        expense.setTripId(tripId);
        expense.setCreatedBy(userId);
        fill(expense, tripId, form);
        return expenseRepository.save(expense).getId();
    }

    @Override
    @Transactional(readOnly = true)
    public ExpenseForm editForm(Long tripId, Long expenseId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        Expense e = expense(tripId, expenseId);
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
        permissionService.requireOwner(tripId, userId);
        requireNotCompleted(tripId);
        Expense e = expense(tripId, expenseId);
        requireNotLocked(e);
        fill(e, tripId, form);
        expenseRepository.save(e);
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long expenseId, Long userId) {
        permissionService.requireOwner(tripId, userId);
        requireNotCompleted(tripId);
        Expense e = expense(tripId, expenseId);
        requireNotLocked(e);
        expenseRepository.delete(e);
    }

    /** Copies the form into the expense and computes the shares; payer and participants must be ACTIVE members. */
    private void fill(Expense expense, Long tripId, ExpenseForm form) {
        long amount = wholeDong(form.getAmount(), "Số tiền");
        if (amount <= 0) {
            throw new ExpenseRuleException("Số tiền phải lớn hơn 0.");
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
                throw new ExpenseRuleException("Tổng các phần (" + sum + " đ) phải bằng số tiền khoản chi (" + amount + " đ).");
            }
        } else {
            parts = SettlementCalculator.splitEqually(amount, participants, form.getPayerId());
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

    /** DR-24: the expenses of a COMPLETED trip cannot be changed (settling the debts is still allowed). */
    private void requireNotCompleted(Long tripId) {
        tripRepository.findById(tripId).filter(t -> t.getStatus() == TripStatus.COMPLETED).ifPresent(t -> {
            throw new ExpenseRuleException("Chuyến đi đã kết thúc nên không thể thêm, sửa hoặc xóa khoản chi.");
        });
    }

    private void requireNotLocked(Expense e) {
        if (e.getCreatedAt() != null && paymentRepository.existsByTripIdAndStatusAndConfirmedAtAfter(
                e.getTripId(), PaymentStatus.CONFIRMED, e.getCreatedAt())) {
            throw new ExpenseRuleException("Khoản chi này đã được dùng để quyết toán nên không thể sửa hoặc xóa.");
        }
    }

    // ------------------------------------------------------------------ payments (GBR-23)

    @Override
    @Transactional
    public Long recordPayment(Long tripId, Long userId, Long payeeId, BigDecimal amount) {
        permissionService.requireMember(tripId, userId);
        long value = checkPayment(tripId, userId, payeeId, amount);
        Long id = paymentRepository.save(new Settlement(tripId, userId, payeeId, BigDecimal.valueOf(value))).getId();
        notificationService.notify(payeeId, NotificationType.SETTLEMENT, "Xác nhận thanh toán",
                nameOf(userId) + " báo đã chuyển cho bạn " + money(value) + ". Hãy xác nhận khi đã nhận được.",
                expensesLink(tripId));
        return id;
    }

    @Override
    @Transactional
    public Long recordReceived(Long tripId, Long userId, Long payerId, BigDecimal amount) {
        permissionService.requireMember(tripId, userId);
        long value = checkPayment(tripId, payerId, userId, amount);
        Settlement p = new Settlement(tripId, payerId, userId, BigDecimal.valueOf(value));
        p.confirm(LocalDateTime.now());
        return paymentRepository.save(p).getId();
    }

    @Override
    @Transactional
    public void confirmPayment(Long tripId, Long paymentId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Settlement p = payment(tripId, paymentId);
        if (!p.getCreditorId().equals(userId)) {
            throw new AccessDeniedException("Only the creditor confirms a settlement (DR-49)");
        }
        if (p.getStatus() != PaymentStatus.PENDING) {
            throw new ExpenseRuleException("Khoản thanh toán này đã được xác nhận.");
        }
        // Balances may have changed since the payment was recorded: it must still not overpay.
        Map<Long, Long> balances = confirmedBalances(tripId);
        long amount = p.getAmount().longValueExact();
        if (amount > -balances.getOrDefault(p.getDebtorId(), 0L) || amount > balances.getOrDefault(p.getCreditorId(), 0L)) {
            throw new ExpenseRuleException("Số tiền vượt quá số còn nợ hiện tại. Hãy hủy khoản này và ghi nhận lại.");
        }
        p.confirm(LocalDateTime.now());
        paymentRepository.save(p);
        notificationService.notify(p.getDebtorId(), NotificationType.SETTLEMENT, "Thanh toán đã được xác nhận",
                nameOf(userId) + " đã xác nhận nhận " + money(amount) + ".", expensesLink(tripId));
    }

    @Override
    @Transactional
    public void cancelPayment(Long tripId, Long paymentId, Long userId) {
        permissionService.requireMember(tripId, userId);
        Settlement p = payment(tripId, paymentId);
        if (!p.getDebtorId().equals(userId) && !p.getCreditorId().equals(userId)) {
            throw new AccessDeniedException("Only the debtor or the creditor withdraws a settlement");
        }
        if (p.getStatus() != PaymentStatus.PENDING) {
            throw new ExpenseRuleException("Không thể hủy khoản thanh toán đã được xác nhận.");
        }
        paymentRepository.delete(p);
    }

    /**
     * A payment may not be larger than what the payer still owes or what the payee still gets back,
     * counting the payments that are already waiting for confirmation.
     */
    private long checkPayment(Long tripId, Long payerId, Long payeeId, BigDecimal amount) {
        if (payerId == null || payeeId == null || payerId.equals(payeeId)) {
            throw new ExpenseRuleException("Người trả và người nhận phải khác nhau.");
        }
        long value = wholeDong(amount, "Số tiền");
        if (value <= 0) {
            throw new ExpenseRuleException("Số tiền phải lớn hơn 0.");
        }
        List<Settlement> payments = paymentRepository.findByTripIdOrderBySentAtDesc(tripId);
        Map<Long, Long> balances = balances(tripId, payments);
        if (!balances.containsKey(payeeId) || !balances.containsKey(payerId)) {
            throw new ExpenseRuleException("Người này không có khoản nào trong sổ chi tiêu của chuyến đi.");
        }
        long pendingSent = pending(payments, p -> p.getDebtorId().equals(payerId));
        long pendingReceived = pending(payments, p -> p.getCreditorId().equals(payeeId));
        long stillOwes = -balances.get(payerId) - pendingSent;
        long stillGets = balances.get(payeeId) - pendingReceived;
        if (stillOwes <= 0) {
            throw new ExpenseRuleException("Người trả hiện không còn nợ khoản nào.");
        }
        if (stillGets <= 0) {
            throw new ExpenseRuleException("Người nhận hiện không còn được nhận lại khoản nào.");
        }
        long max = Math.min(stillOwes, stillGets);
        if (value > max) {
            throw new ExpenseRuleException("Số tiền tối đa có thể ghi nhận là " + max + " đ.");
        }
        return value;
    }

    private static long pending(List<Settlement> payments, java.util.function.Predicate<Settlement> filter) {
        return payments.stream().filter(p -> p.getStatus() == PaymentStatus.PENDING).filter(filter)
                .mapToLong(p -> p.getAmount().longValueExact()).sum();
    }

    private Map<Long, Long> confirmedBalances(Long tripId) {
        return balances(tripId, paymentRepository.findByTripIdOrderBySentAtDesc(tripId));
    }

    private Map<Long, Long> balances(Long tripId, List<Settlement> payments) {
        Map<Long, Long> result = new LinkedHashMap<>();
        totals(expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(tripId), payments)
                .forEach((user, t) -> result.put(user, t.balance()));
        return result;
    }

    private static Map<Long, Totals> totals(List<Expense> expenses, List<Settlement> payments) {
        List<ExpenseLine> lines = expenses.stream().map(e -> new ExpenseLine(e.getPayerId(), e.getAmount().longValueExact(),
                e.getShares().stream().collect(Collectors.toMap(ExpenseShare::getUserId,
                        s -> s.getShareAmount().longValueExact(), Long::sum, LinkedHashMap::new)))).toList();
        List<PaymentLine> confirmed = payments.stream().filter(p -> p.getStatus() == PaymentStatus.CONFIRMED)
                .map(p -> new PaymentLine(p.getDebtorId(), p.getCreditorId(), p.getAmount().longValueExact())).toList();
        return SettlementCalculator.totals(lines, confirmed);
    }

    // ------------------------------------------------------------------ helpers

    private Expense expense(Long tripId, Long expenseId) {
        return expenseRepository.findByIdAndTripId(expenseId, tripId)
                .orElseThrow(() -> new NotFoundException("Expense " + expenseId));
    }

    private Settlement payment(Long tripId, Long paymentId) {
        return paymentRepository.findByIdAndTripId(paymentId, tripId)
                .orElseThrow(() -> new NotFoundException("Payment " + paymentId));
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

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Một thành viên");
    }

    private static String money(long value) {
        return String.format("%,d đ", value).replace(',', '.');
    }

    private static String expensesLink(Long tripId) {
        return "/trips/" + tripId + "/group/expenses";
    }

    private static String name(Map<Long, String> names, Long userId) {
        return names.getOrDefault(userId, "Người dùng #" + userId);
    }
}
