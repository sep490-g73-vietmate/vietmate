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
import org.junit.jupiter.api.DisplayName;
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
    private static final Long CHI_ACTIVE = 5L;   // a third ACTIVE member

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
        when(permissionService.isActiveMember(TRIP, CHI_ACTIVE)).thenReturn(true);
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
    @DisplayName("UC114: the Trip Owner adds an expense split equally; the people who share it are told")
    void ownerAddsAnEqualExpense() {
        service.add(TRIP, OWNER, form(100_000, OWNER, BINH, OWNER));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        Expense e = saved.getValue();
        assertThat(e.getDescription()).isEqualTo("Ăn tối");
        assertThat(e.getShares()).extracting(ExpenseShare::getUserId).containsExactly(OWNER, BINH);
        assertThat(e.getShares()).extracting(s -> s.getShareAmount().longValue()).containsExactly(50_000L, 50_000L);
        assertThat(e.getCreatedBy()).isEqualTo(OWNER);
        verify(notificationService).notifyAll(eq(List.of(BINH)), eq(com.vietmate.notification.entity.NotificationType.EXPENSE),
                anyString(), contains("Ăn tối"), eq("/trips/10/group/expenses"));
    }

    @Test
    @DisplayName("UC114, DR-23: 100.000 split between 3 people: the payer carries 33.334, the others 33.333")
    void hundredThousandByThree() {
        service.add(TRIP, OWNER, form(100_000, BINH, OWNER, BINH, CHI_ACTIVE));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        assertThat(saved.getValue().getShares()).extracting(ExpenseShare::getUserId, x -> x.getShareAmount().longValue())
                .containsExactly(org.assertj.core.groups.Tuple.tuple(OWNER, 33_333L), org.assertj.core.groups.Tuple.tuple(BINH, 33_334L),
                        org.assertj.core.groups.Tuple.tuple(CHI_ACTIVE, 33_333L));
    }

    @Test
    @DisplayName("UC114, DR-23: the remainder of an equal split goes to the payer")
    void theRemainderOfAnEqualSplitGoesToThePayer() {
        service.add(TRIP, OWNER, form(100_001, BINH, OWNER, BINH));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        assertThat(saved.getValue().getShares()).extracting(s -> s.getShareAmount().longValue()).containsExactly(50_000L, 50_001L);
    }

    @Test
    @DisplayName("UC114 – UC116, DR-24: a COMPLETED trip refuses changes with MSG102")
    void theExpensesOfACompletedTripAreFrozen() {
        tripRepository.findById(TRIP).orElseThrow().setStatus(com.vietmate.itinerary.entity.TripStatus.COMPLETED);

        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, OWNER, OWNER))).hasMessage(ExpenseMessages.MSG102_COMPLETED);
        expense(1, 90_000, OWNER, Map.of(OWNER, 90_000L), LocalDateTime.now());
        assertThatThrownBy(() -> service.update(TRIP, 1L, OWNER, form(1, OWNER, OWNER))).hasMessage(ExpenseMessages.MSG102_COMPLETED);
        assertThatThrownBy(() -> service.delete(TRIP, 1L, OWNER)).hasMessage(ExpenseMessages.MSG102_COMPLETED);
        assertThat(service.overview(TRIP, OWNER).canManage()).isFalse();
    }

    @Test
    @DisplayName("UC114, GBR-02: a member who is not the Trip Owner is refused (MSG07, 403)")
    void onlyTheOwnerRecordsExpenses() {
        assertThatThrownBy(() -> service.add(TRIP, BINH, form(100_000, BINH, BINH))).isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    @DisplayName("UC114, DR-21: payer and participants must be ACTIVE members")
    void payerAndParticipantsMustBeActiveMembers() {
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, CHI, OWNER)))
                .isInstanceOf(ExpenseRuleException.class);
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(100_000, OWNER, OWNER, STRANGER)))
                .isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    @DisplayName("UC114, DR-22: custom parts that do not add up give MSG100")
    void customPartsMustAddUpToTheAmount() {
        ExpenseForm f = form(100_000, OWNER, OWNER, BINH);
        f.setSplitType(SplitType.CUSTOM);
        f.setCustomAmounts(Map.of(OWNER, BigDecimal.valueOf(30_000), BINH, BigDecimal.valueOf(60_000)));

        assertThatThrownBy(() -> service.add(TRIP, OWNER, f)).isInstanceOf(ExpenseRuleException.class)
                .hasMessage(ExpenseMessages.msg100SharesTotal(100_000));

        f.setCustomAmounts(Map.of(OWNER, BigDecimal.valueOf(30_000), BINH, BigDecimal.valueOf(70_000)));
        service.add(TRIP, OWNER, f);
        verify(expenseRepository).save(any());
    }

    @Test
    @DisplayName("UC114: amount 0 gives MSG04; fractions of a đồng are refused")
    void fractionsOfADongAreRefused() {
        assertThatThrownBy(() -> service.add(TRIP, OWNER, form(0, OWNER, OWNER))).hasMessage(ExpenseMessages.MSG04_AMOUNT);
        ExpenseForm f = form(1, OWNER, OWNER);
        f.setAmount(new BigDecimal("1000.5"));
        assertThatThrownBy(() -> service.add(TRIP, OWNER, f)).isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    @DisplayName("UC097, UC098: overview keeps the balance of a member who left")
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
    @DisplayName("UC097: someone outside the trip is refused (MSG07, 403)")
    void strangersCannotSeeTheBook() {
        assertThatThrownBy(() -> service.overview(TRIP, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC115, UC116, GBR-23: an expense before a CONFIRMED settlement is locked (MSG101)")
    void expensesBeforeAConfirmedPaymentAreLocked() {
        LocalDateTime created = LocalDateTime.now().minusDays(2);
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), created);
        when(paymentRepository.existsByTripIdAndStatusAndConfirmedAtAfter(TRIP, PaymentStatus.CONFIRMED, created)).thenReturn(true);

        assertThatThrownBy(() -> service.delete(TRIP, 1L, OWNER)).hasMessage(ExpenseMessages.MSG101_LOCKED);
        assertThatThrownBy(() -> service.update(TRIP, 1L, OWNER, form(1, OWNER, OWNER))).hasMessage(ExpenseMessages.MSG101_LOCKED);
        assertThatThrownBy(() -> service.editForm(TRIP, 1L, OWNER)).hasMessage(ExpenseMessages.MSG101_LOCKED);
        verify(expenseRepository, never()).delete(any());
    }

}
