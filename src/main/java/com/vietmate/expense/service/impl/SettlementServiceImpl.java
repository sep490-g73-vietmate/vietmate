package com.vietmate.expense.service.impl;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.expense.entity.PaymentStatus;
import com.vietmate.expense.entity.Settlement;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.service.ExpenseRuleException;
import com.vietmate.expense.service.SettlementService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.vietmate.expense.service.ExpenseMessages.*;

/**
 * UC099, UC100 (see {@link SettlementService}). Owner: Tỉnh.
 * Members who left the trip keep their balance and may still settle it (GBR-23), so the checks use "member of the
 * book" (has a balance) rather than "ACTIVE member".
 */
@Service
public class SettlementServiceImpl implements SettlementService {

    private final SettlementRepository settlementRepository;
    private final ExpenseLedger ledger;
    private final TripPermissionService permissionService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    public SettlementServiceImpl(SettlementRepository settlementRepository, ExpenseLedger ledger,
                                 TripPermissionService permissionService, UserRepository userRepository,
                                 NotificationService notificationService, Optional<Clock> clock) {
        this.settlementRepository = settlementRepository;
        this.ledger = ledger;
        this.permissionService = permissionService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.clock = clock.orElseGet(Clock::systemDefaultZone);
    }

    // ------------------------------------------------------------------ UC099

    @Override
    @Transactional
    public String markSent(Long tripId, Long debtorId, Long creditorId, BigDecimal amount) {
        Map<Long, Long> balances = ledger.balances(tripId);
        requireInBook(tripId, debtorId, balances);
        if (creditorId == null || creditorId.equals(debtorId) || !balances.containsKey(creditorId)) {
            throw new ExpenseRuleException(MSG92_HANDLED);
        }
        long owed = -balances.getOrDefault(debtorId, 0L);
        if (owed <= 0) {
            throw new AccessDeniedException("Only a debtor marks a transfer as sent (UC099)");   // MSG07
        }
        long value = wholeDong(amount);
        long getsBack = balances.getOrDefault(creditorId, 0L);
        List<Settlement> all = settlementRepository.findByTripIdOrderBySentAtDesc(tripId);
        boolean pendingPair = all.stream().anyMatch(s -> s.getStatus() == PaymentStatus.PENDING
                && s.getDebtorId().equals(debtorId) && s.getCreditorId().equals(creditorId));
        long pendingSent = pendingSum(all, debtorId, true);
        long pendingReceived = pendingSum(all, creditorId, false);
        if (pendingPair || value <= 0 || value > owed - pendingSent || value > getsBack - pendingReceived) {
            throw new ExpenseRuleException(MSG92_HANDLED);   // a PENDING one already, or an amount that is not valid
        }
        Settlement s = new Settlement(tripId, debtorId, creditorId, BigDecimal.valueOf(value));
        settlementRepository.save(s);
        notificationService.notify(creditorId, NotificationType.SETTLEMENT, "Xác nhận đã nhận tiền",
                nameOf(debtorId) + " báo đã chuyển cho bạn " + money(value) + ". Hãy xác nhận khi đã nhận được.", link(tripId));
        return nameOf(creditorId);
    }

    // ------------------------------------------------------------------ UC100

    @Override
    @Transactional
    public boolean confirmReceived(Long tripId, Long settlementId, Long creditorId) {
        Settlement s = pendingOf(tripId, settlementId, creditorId);
        s.confirm(LocalDateTime.now(clock));
        settlementRepository.save(s);
        notificationService.notify(s.getDebtorId(), NotificationType.SETTLEMENT, "Khoản chuyển đã được xác nhận",
                nameOf(creditorId) + " đã xác nhận nhận " + money(s.getAmount().longValueExact()) + ".", link(tripId));
        return ledger.balances(tripId).values().stream().allMatch(b -> b == 0);
    }

    @Override
    @Transactional
    public void notReceived(Long tripId, Long settlementId, Long creditorId) {
        Settlement s = pendingOf(tripId, settlementId, creditorId);
        settlementRepository.delete(s);
        notificationService.notify(s.getDebtorId(), NotificationType.SETTLEMENT, "Người nhận chưa nhận được tiền",
                nameOf(creditorId) + " chưa nhận được " + money(s.getAmount().longValueExact())
                        + ". Hãy kiểm tra lại giao dịch và báo đã chuyển khi chuyển lại.", link(tripId));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasOpenBalance(Long tripId, Long userId) {
        if (ledger.balances(tripId).getOrDefault(userId, 0L) != 0) {
            return true;
        }
        return settlementRepository.findByTripIdOrderBySentAtDesc(tripId).stream()
                .anyMatch(s -> s.getStatus() == PaymentStatus.PENDING
                        && (s.getDebtorId().equals(userId) || s.getCreditorId().equals(userId)));
    }

    // ------------------------------------------------------------------ helpers

    /** The settlement of this trip, addressed to {@code creditorId} (MSG07 otherwise) and still PENDING (MSG92 otherwise). */
    private Settlement pendingOf(Long tripId, Long settlementId, Long creditorId) {
        Settlement s = settlementRepository.findByIdAndTripId(settlementId, tripId)
                .orElseThrow(() -> new NotFoundException("Settlement " + settlementId));
        if (!s.getCreditorId().equals(creditorId)) {
            throw new AccessDeniedException("Only the creditor answers a settlement (UC100)");
        }
        if (s.getStatus() != PaymentStatus.PENDING) {
            throw new ExpenseRuleException(MSG92_HANDLED);
        }
        return s;
    }

    /** ACTIVE members, and people who left but still have a balance in the book (GBR-23). */
    private void requireInBook(Long tripId, Long userId, Map<Long, Long> balances) {
        if (!permissionService.isActiveMember(tripId, userId) && !balances.containsKey(userId)) {
            throw new AccessDeniedException("Not in the expense book of trip " + tripId);
        }
    }

    private static long pendingSum(List<Settlement> all, Long user, boolean sent) {
        return all.stream().filter(s -> s.getStatus() == PaymentStatus.PENDING)
                .filter(s -> sent ? s.getDebtorId().equals(user) : s.getCreditorId().equals(user))
                .mapToLong(s -> s.getAmount().longValueExact()).sum();
    }

    private static long wholeDong(BigDecimal amount) {
        if (amount == null || amount.stripTrailingZeros().scale() > 0) {
            throw new ExpenseRuleException(MSG92_HANDLED);
        }
        return amount.longValueExact();
    }

    private String nameOf(Long userId) {
        return userRepository.findById(userId).map(User::getFullName).orElse("Một thành viên");
    }

    private static String link(Long tripId) {
        return "/trips/" + tripId + "/group/expenses";
    }
}
