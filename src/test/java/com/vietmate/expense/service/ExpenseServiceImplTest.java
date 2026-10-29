package com.vietmate.expense.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.expense.dto.ExpenseForm;
import com.vietmate.expense.dto.ExpenseOverview;
import com.vietmate.expense.entity.*;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.SettlementRepository;
import com.vietmate.expense.repository.TripMemberLookup;
import com.vietmate.expense.service.impl.ExpenseServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.AdditionalMatchers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExpenseServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;   // An
    private static final Long BINH = 2L;
    private static final Long CHI = 3L;     // left the trip
    private static final Long STRANGER = 9L;

    @Mock ExpenseRepository expenseRepository;
    @Mock SettlementRepository paymentRepository;
    @Mock TripMemberLookup memberLookup;
    @Mock TripRepository tripRepository;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock NotificationService notificationService;

    private ExpenseServiceImpl service;
    private final List<Expense> expenses = new ArrayList<>();
    private final List<Settlement> payments = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new ExpenseServiceImpl(expenseRepository, paymentRepository, memberLookup, tripRepository,
                permissionService, userRepository, notificationService);
        Trip trip = new Trip();
        trip.setId(TRIP);
        trip.setTitle("Đà Lạt");
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip));
        when(permissionService.isActiveMember(TRIP, OWNER)).thenReturn(true);
        when(permissionService.isActiveMember(TRIP, BINH)).thenReturn(true);
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(eq(TRIP), AdditionalMatchers.not(eq(OWNER)));
        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, STRANGER);
        TripMember chi = new TripMember(TRIP, CHI, TripRole.MEMBER);
        chi.setStatus(MemberStatus.LEFT);
        when(memberLookup.findAllOfTrip(TRIP)).thenReturn(List.of(
                new TripMember(TRIP, OWNER, TripRole.OWNER), new TripMember(TRIP, BINH, TripRole.MEMBER), chi));
        when(userRepository.findAllById(any())).thenReturn(List.of(user(OWNER, "An"), user(BINH, "Bình"), user(CHI, "Chi")));
        when(expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(TRIP)).thenReturn(expenses);
        when(paymentRepository.findByTripIdOrderBySentAtDesc(TRIP)).thenReturn(payments);
        when(expenseRepository.save(any())).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            if (e.getId() == null) e.setId(100L + expenses.size());
            return e;
        });
        when(paymentRepository.save(any())).thenAnswer(inv -> {
            Settlement p = inv.getArgument(0);
            if (p.getId() == null) p.setId(500L + payments.size());
            return p;
        });
    }

    private static User user(Long id, String name) {
        User u = new User("u" + id + "@vm.vn", "u" + id, name, "x");
        u.setId(id);
        return u;
    }

    private static ExpenseForm form(long amount, Long payer, Long... participants) {
        ExpenseForm f = new ExpenseForm();
        f.setDescription(" Ăn tối ");
        f.setAmount(BigDecimal.valueOf(amount));
        f.setCategory(ExpenseCategory.FOOD);
        f.setExpenseDate(LocalDate.of(2026, 11, 2));
        f.setPayerId(payer);
        f.setParticipantIds(new ArrayList<>(List.of(participants)));
        return f;
    }

    /** An existing expense, created at the given time. */
    private Expense expense(long id, long amount, Long payer, Map<Long, Long> parts, LocalDateTime createdAt) {
        Expense e = new Expense();
        e.setId(id);
        e.setTripId(TRIP);
        e.setPayerId(payer);
        e.setDescription("Khoản " + id);
        e.setAmount(BigDecimal.valueOf(amount));
        e.setExpenseDate(LocalDate.of(2026, 11, 1));
        e.setCreatedAt(createdAt);
        e.replaceShares(parts.entrySet().stream().map(x -> new ExpenseShare(x.getKey(), BigDecimal.valueOf(x.getValue()))).toList());
        expenses.add(e);
        when(expenseRepository.findByIdAndTripId(id, TRIP)).thenReturn(Optional.of(e));
        return e;
    }

    @Test
    void ownerAddsAnEqualExpense() {
        service.add(TRIP, OWNER, form(100_000, OWNER, BINH, OWNER));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        Expense e = saved.getValue();
        assertThat(e.getDescription()).isEqualTo("Ăn tối");
        assertThat(e.getShares()).extracting(ExpenseShare::getUserId).containsExactly(OWNER, BINH);
        assertThat(e.getShares()).extracting(s -> s.getShareAmount().longValue()).containsExactly(50_000L, 50_000L);
        assertThat(e.getCreatedBy()).isEqualTo(OWNER);
    }

    @Test
    void theRemainderOfAnEqualSplitGoesToThePayer() {
        service.add(TRIP, OWNER, form(100_001, BINH, OWNER, BINH));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        assertThat(saved.getValue().getShares()).extracting(s -> s.getShareAmount().longValue()).containsExactly(50_000L, 50_001L);
    }

    @Test
    void theExpensesOfACompletedTripAreFrozen() {
        tripRepository.findById(TRIP).orElseThrow().setStatus(com.vietmate.itinerary.entity.TripStatus.COMPLETED);

        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, OWNER, OWNER))).isInstanceOf(ExpenseRuleException.class);
        assertThat(service.overview(TRIP, OWNER).canManage()).isFalse();
    }

    @Test
    void onlyTheOwnerRecordsExpenses() {
        assertThatThrownBy(() -> service.add(TRIP, BINH, form(100_000, BINH, BINH))).isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void payerAndParticipantsMustBeActiveMembers() {
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, CHI, OWNER)))
                .isInstanceOf(ExpenseRuleException.class);
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, OWNER, OWNER, STRANGER)))
                .isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    void customPartsMustAddUpToTheAmount() {
        ExpenseForm f = form(100_000, OWNER, OWNER, BINH);
        f.setSplitType(SplitType.CUSTOM);
        f.setCustomAmounts(Map.of(OWNER, BigDecimal.valueOf(30_000), BINH, BigDecimal.valueOf(60_000)));

        assertThatThrownBy(() -> service.add(TRIP, OWNER, f)).isInstanceOf(ExpenseRuleException.class).hasMessageContaining("Tổng");

        f.setCustomAmounts(Map.of(OWNER, BigDecimal.valueOf(30_000), BINH, BigDecimal.valueOf(70_000)));
        service.add(TRIP, OWNER, f);
        verify(expenseRepository).save(any());
    }

    @Test
    void fractionsOfADongAreRefused() {
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(0, OWNER, OWNER))).isInstanceOf(ExpenseRuleException.class);
        ExpenseForm f = form(1, OWNER, OWNER);
        f.setAmount(new BigDecimal("1000.5"));
        assertThatThrownBy(() -> service.add(TRIP, OWNER, f)).isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    void overviewKeepsTheBalanceOfAMemberWhoLeft() {
        expense(1, 300_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L, CHI, 100_000L), LocalDateTime.now());

        ExpenseOverview o = service.overview(TRIP, BINH);

        assertThat(o.total()).isEqualTo(300_000);
        assertThat(o.canManage()).isFalse();
        assertThat(o.myBalance()).isEqualTo(-100_000);
        assertThat(o.balances()).filteredOn(b -> b.userId().equals(CHI)).singleElement()
                .satisfies(b -> {
                    assertThat(b.left()).isTrue();
                    assertThat(b.balance()).isEqualTo(-100_000);
                });
        assertThat(o.members()).extracting(ExpenseOverview.Person::userId).containsExactly(OWNER, BINH);
        assertThat(o.suggestions()).hasSize(2).allMatch(s -> s.toId().equals(OWNER));
        assertThat(o.settled()).isFalse();
    }

    @Test
    void strangersCannotSeeTheBook() {
        assertThatThrownBy(() -> service.overview(TRIP, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void paymentWaitsForThePayeeAndThenCounts() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), LocalDateTime.now().minusDays(1));

        service.recordPayment(TRIP, BINH, OWNER, BigDecimal.valueOf(100_000));
        Settlement p = captureSavedPayment();
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PENDING);
        payments.add(p);
        when(paymentRepository.findByIdAndTripId(p.getId(), TRIP)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.confirmPayment(TRIP, p.getId(), BINH)).isInstanceOf(AccessDeniedException.class);
        service.confirmPayment(TRIP, p.getId(), OWNER);

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.CONFIRMED);
        assertThat(service.overview(TRIP, OWNER).settled()).isTrue();
    }

    @Test
    void aPaymentCannotBeLargerThanTheDebt() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), LocalDateTime.now());

        assertThatThrownBy(() -> service.recordPayment(TRIP, BINH, OWNER, BigDecimal.valueOf(150_000)))
                .isInstanceOf(ExpenseRuleException.class).hasMessageContaining("100000");
        assertThatThrownBy(() -> service.recordPayment(TRIP, OWNER, BINH, BigDecimal.valueOf(10_000)))
                .isInstanceOf(ExpenseRuleException.class);   // An owes nothing
        assertThatThrownBy(() -> service.recordPayment(TRIP, BINH, BINH, BigDecimal.valueOf(10_000)))
                .isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    void pendingPaymentsCountAgainstTheDebt() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), LocalDateTime.now());
        Settlement waiting = new Settlement(TRIP, BINH, OWNER, BigDecimal.valueOf(80_000));
        payments.add(waiting);

        assertThatThrownBy(() -> service.recordPayment(TRIP, BINH, OWNER, BigDecimal.valueOf(30_000)))
                .isInstanceOf(ExpenseRuleException.class).hasMessageContaining("20000");
    }

    @Test
    void thePayeeCanRecordCashFromAMemberWhoLeft() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, CHI, 100_000L), LocalDateTime.now());

        service.recordReceived(TRIP, OWNER, CHI, BigDecimal.valueOf(100_000));

        Settlement p = captureSavedPayment();
        assertThat(p.getDebtorId()).isEqualTo(CHI);
        assertThat(p.getCreditorId()).isEqualTo(OWNER);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.CONFIRMED);
    }

    @Test
    void expensesBeforeAConfirmedPaymentAreLocked() {
        LocalDateTime created = LocalDateTime.now().minusDays(2);
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), created);
        when(paymentRepository.existsByTripIdAndStatusAndConfirmedAtAfter(TRIP, PaymentStatus.CONFIRMED, created)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(TRIP, 1L, OWNER)).isInstanceOf(ExpenseRuleException.class);
        assertThatThrownBy(() -> service.update(TRIP, 1L, OWNER, form(1, OWNER, OWNER))).isInstanceOf(ExpenseRuleException.class);
        verify(expenseRepository, never()).delete(any());
    }

    @Test
    void confirmedPaymentsCannotBeCancelled() {
        Settlement p = new Settlement(TRIP, BINH, OWNER, BigDecimal.TEN);
        p.setId(7L);
        p.confirm(LocalDateTime.now());
        when(paymentRepository.findByIdAndTripId(7L, TRIP)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.cancelPayment(TRIP, 7L, BINH)).isInstanceOf(ExpenseRuleException.class);
        verify(paymentRepository, never()).delete(any());
    }

    private Settlement captureSavedPayment() {
        ArgumentCaptor<Settlement> saved = ArgumentCaptor.forClass(Settlement.class);
        verify(paymentRepository, atLeastOnce()).save(saved.capture());
        return saved.getValue();
    }
}
