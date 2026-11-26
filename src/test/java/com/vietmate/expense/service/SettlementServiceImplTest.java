package com.vietmate.expense.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.expense.entity.*;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.service.impl.ExpenseLedger;
import com.vietmate.expense.service.impl.SettlementServiceImpl;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC099, UC100 settling up (GBR-23, DR-49) with the GBR-23 example: An +800k, Bình -100k, Chi -700k. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SettlementServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long AN = 1L, BINH = 2L, CHI = 3L, STRANGER = 9L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 20, 0);

    @Mock ExpenseRepository expenseRepository;
    @Mock SettlementRepository settlementRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock NotificationService notificationService;

    private SettlementServiceImpl service;
    private final List<Settlement> settlements = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new SettlementServiceImpl(settlementRepository, new ExpenseLedger(expenseRepository, settlementRepository),
                permissionService, userRepository, notificationService, Optional.of(clock));
        for (Long m : List.of(AN, BINH, CHI)) {
            when(permissionService.isActiveMember(TRIP, m)).thenReturn(true);
        }
        when(expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(TRIP)).thenReturn(List.of(
                expense(AN, 1_500_000, Map.of(AN, 500_000L, BINH, 500_000L, CHI, 500_000L)),
                expense(BINH, 600_000, Map.of(AN, 200_000L, BINH, 200_000L, CHI, 200_000L))));
        when(settlementRepository.findByTripIdOrderBySentAtDesc(TRIP)).thenAnswer(inv -> List.copyOf(settlements));
        when(settlementRepository.save(any())).thenAnswer(inv -> {
            Settlement s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(500L + settlements.size());
                settlements.add(s);
            }
            return s;
        });
        doAnswer(inv -> settlements.remove(inv.<Settlement>getArgument(0))).when(settlementRepository).delete(any());
        when(settlementRepository.findByIdAndTripId(anyLong(), eq(TRIP))).thenAnswer(inv ->
                settlements.stream().filter(s -> s.getId().equals(inv.getArgument(0))).findFirst());
        when(userRepository.findById(anyLong())).thenAnswer(inv -> {
            User u = new User("x@vm.vn", "x", Map.of(AN, "An", BINH, "Bình", CHI, "Chi").getOrDefault(inv.<Long>getArgument(0), "?"), "x");
            return Optional.of(u);
        });
    }

    private static Expense expense(Long payer, long amount, Map<Long, Long> parts) {
        Expense e = new Expense();
        e.setTripId(TRIP);
        e.setPayerId(payer);
        e.setAmount(BigDecimal.valueOf(amount));
        e.replaceShares(parts.entrySet().stream().map(x -> new ExpenseShare(x.getKey(), BigDecimal.valueOf(x.getValue()))).toList());
        return e;
    }

    private Settlement pending(Long debtor, Long creditor, long amount) {
        service.markSent(TRIP, debtor, creditor, BigDecimal.valueOf(amount));
        return settlements.get(settlements.size() - 1);
    }

    @Test
    @DisplayName("UC099 markSent: Chi reports 700k to An: PENDING, An is told, returns An's name for MSG104")
    void markSent() {
        assertThat(service.markSent(TRIP, CHI, AN, BigDecimal.valueOf(700_000))).isEqualTo("An");

        Settlement s = settlements.get(0);
        assertThat(s.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(s.getDebtorId()).isEqualTo(CHI);
        assertThat(s.getAmount()).isEqualByComparingTo("700000");
        verify(notificationService).notify(eq(AN), eq(NotificationType.SETTLEMENT), anyString(), contains("Chi"), anyString());
    }

    @Test
    @DisplayName("UC099 markSent by someone who does not owe (An is owed money) is refused (MSG07)")
    void markSentByNonDebtor() {
        assertThatThrownBy(() -> service.markSent(TRIP, AN, BINH, BigDecimal.valueOf(10_000))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.markSent(TRIP, STRANGER, AN, BigDecimal.valueOf(10_000))).isInstanceOf(AccessDeniedException.class);
        assertThat(settlements).isEmpty();
    }

    @Test
    @DisplayName("UC099 markSent twice for the same pair while PENDING gives MSG92 (DR-49)")
    void markSentDuplicate() {
        pending(CHI, AN, 300_000);
        assertThatThrownBy(() -> service.markSent(TRIP, CHI, AN, BigDecimal.valueOf(100_000)))
                .isInstanceOf(ExpenseRuleException.class).hasMessage(ExpenseMessages.MSG92_HANDLED);
        assertThat(settlements).hasSize(1);
    }

    @Test
    @DisplayName("UC099 amount 0, above what is still owed, or a fraction of a đồng gives MSG92")
    void markSentInvalidAmount() {
        for (String amount : List.of("0", "100001", "50000.5")) {
            assertThatThrownBy(() -> service.markSent(TRIP, BINH, AN, new BigDecimal(amount)))
                    .isInstanceOf(ExpenseRuleException.class).hasMessage(ExpenseMessages.MSG92_HANDLED);
        }
        assertThat(service.markSent(TRIP, BINH, AN, BigDecimal.valueOf(100_000))).isEqualTo("An");   // exactly what is owed
    }

    @Test
    @DisplayName("UC100 confirm: CONFIRMED with confirmed_at, Chi told; Bình still owes so not all settled (MSG105)")
    void confirm() {
        Settlement s = pending(CHI, AN, 700_000);
        boolean allSettled = service.confirmReceived(TRIP, s.getId(), AN);

        assertThat(s.getStatus()).isEqualTo(PaymentStatus.CONFIRMED);
        assertThat(s.getConfirmedAt()).isEqualTo(NOW);
        assertThat(allSettled).isFalse();
        verify(notificationService).notify(eq(CHI), eq(NotificationType.SETTLEMENT), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("UC100 confirm of the last debt: everybody at 0 (MSG103)")
    void confirmLast() {
        service.confirmReceived(TRIP, pending(CHI, AN, 700_000).getId(), AN);
        assertThat(service.confirmReceived(TRIP, pending(BINH, AN, 100_000).getId(), AN)).isTrue();
    }

    @Test
    @DisplayName("UC100 confirm by someone who is not the creditor is refused (MSG07); an answered one gives MSG92")
    void confirmByOther() {
        Settlement s = pending(CHI, AN, 700_000);
        assertThatThrownBy(() -> service.confirmReceived(TRIP, s.getId(), CHI)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.confirmReceived(TRIP, s.getId(), BINH)).isInstanceOf(AccessDeniedException.class);
        assertThat(s.getStatus()).isEqualTo(PaymentStatus.PENDING);

        service.confirmReceived(TRIP, s.getId(), AN);
        assertThatThrownBy(() -> service.confirmReceived(TRIP, s.getId(), AN)).hasMessage(ExpenseMessages.MSG92_HANDLED);
    }

    @Test
    @DisplayName("Chưa nhận được: the PENDING settlement is deleted and the debtor told; only the creditor may do it")
    void notReceived() {
        Settlement s = pending(BINH, AN, 100_000);
        assertThatThrownBy(() -> service.notReceived(TRIP, s.getId(), BINH)).isInstanceOf(AccessDeniedException.class);

        service.notReceived(TRIP, s.getId(), AN);

        assertThat(settlements).isEmpty();
        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(notificationService).notify(eq(BINH), eq(NotificationType.SETTLEMENT), anyString(), content.capture(), anyString());
        assertThat(content.getValue()).contains("chưa nhận được");
        // Bình can report it again afterwards
        assertThat(service.markSent(TRIP, BINH, AN, BigDecimal.valueOf(100_000))).isEqualTo("An");
    }

    @Test
    @DisplayName("Chưa nhận được on a CONFIRMED settlement gives MSG92 and deletes nothing")
    void notReceivedConfirmed() {
        Settlement s = pending(CHI, AN, 700_000);
        service.confirmReceived(TRIP, s.getId(), AN);
        assertThatThrownBy(() -> service.notReceived(TRIP, s.getId(), AN)).hasMessage(ExpenseMessages.MSG92_HANDLED);
        assertThat(settlements).containsExactly(s);
    }
}
