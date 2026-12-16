package com.vietmate.expense.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.expense.dto.ExpenseFilter;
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
        assertThat(service.overview(TRIP, BINH).canAdd()).isFalse();
    }

    @Test
    @DisplayName("UC114: every ACTIVE member records an expense; the payer and the people who share it are told")
    void everyMemberRecordsExpenses() {
        service.add(TRIP, BINH, form(100_000, CHI_ACTIVE, OWNER, BINH));

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(BINH);
        verify(notificationService).notifyAll(eq(List.of(CHI_ACTIVE, OWNER)), eq(com.vietmate.notification.entity.NotificationType.EXPENSE),
                anyString(), contains("Ăn tối"), eq("/trips/10/group/expenses"));
    }

    @Test
    @DisplayName("UC114: someone who is not an ACTIVE member is refused (MSG07, 403)")
    void strangersCannotRecordExpenses() {
        assertThatThrownBy(() -> service.add(TRIP, STRANGER, form(100_000, OWNER, OWNER))).isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    @DisplayName("UC115, UC116, GBR-02: the recorder edits and deletes their own expense")
    void theRecorderChangesTheirOwnExpense() {
        expense(1, 90_000, OWNER, Map.of(OWNER, 45_000L, BINH, 45_000L), LocalDateTime.now()).setCreatedBy(BINH);

        assertThat(service.editForm(TRIP, 1L, BINH).getAmount()).isEqualByComparingTo("90000");
        service.update(TRIP, 1L, BINH, form(80_000, OWNER, OWNER, BINH));
        service.delete(TRIP, 1L, BINH);

        verify(expenseRepository).save(any());
        verify(expenseRepository).delete(any());
    }

    @Test
    @DisplayName("UC115, UC116, GBR-02: another member cannot change it (MSG07, 403); the Trip Owner can")
    void anotherMemberCannotChangeAnExpense() {
        expense(1, 90_000, OWNER, Map.of(OWNER, 45_000L, BINH, 45_000L), LocalDateTime.now()).setCreatedBy(BINH);

        assertThatThrownBy(() -> service.editForm(TRIP, 1L, CHI_ACTIVE)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.update(TRIP, 1L, CHI_ACTIVE, form(1, OWNER, OWNER))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.delete(TRIP, 1L, CHI_ACTIVE)).isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
        verify(expenseRepository, never()).delete(any());

        service.delete(TRIP, 1L, OWNER);
        verify(expenseRepository).delete(any());
    }

    @Test
    @DisplayName("UC097: each row tells whether the viewer may edit it; a closed round is read-only for the recorder too")
    void rowsTellWhoMayEdit() {
        expense(1, 90_000, OWNER, Map.of(OWNER, 90_000L), LocalDateTime.now()).setCreatedBy(BINH);
        expense(2, 50_000, OWNER, Map.of(OWNER, 50_000L), LocalDateTime.now()).setCreatedBy(OWNER);
        Expense closed = expense(3, 10_000, BINH, Map.of(BINH, 10_000L), LocalDateTime.now());
        closed.setCreatedBy(BINH);
        closed.setSplitId(1L);

        ExpenseOverview member = service.overview(TRIP, BINH);
        assertThat(member.canAdd()).isTrue();
        assertThat(member.canManage()).isFalse();
        assertThat(member.expenses()).extracting(ExpenseOverview.Row::canEdit).containsExactly(true, false, false);
        assertThat(member.expenses().get(0).createdByName()).isEqualTo("Bình");
        assertThat(service.overview(TRIP, OWNER).expenses()).extracting(ExpenseOverview.Row::canEdit).containsExactly(true, true, false);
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
    @DisplayName("DEF-64: a member who left and still owes money keeps a page with only their own payments")
    void aMemberWhoLeftWithADebtStillSeesTheirPayments() {
        expense(1, 300_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L, CHI, 100_000L), LocalDateTime.now());

        ExpenseOverview o = service.overview(TRIP, CHI);

        assertThat(o.leftTrip()).isTrue();
        assertThat(o.myBalance()).isEqualTo(-100_000);
        assertThat(o.owner()).isFalse();
        assertThat(o.canManage()).isFalse();
        assertThat(o.canAdd()).isFalse();
        assertThat(o.expenses()).isEmpty();
    }

    @Test
    @DisplayName("DEF-64: a member who left with nothing owed either way no longer opens the page")
    void aMemberWhoLeftWithoutDebtsIsRefused() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), LocalDateTime.now());

        assertThatThrownBy(() -> service.overview(TRIP, CHI)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC097: someone outside the trip is refused (MSG07, 403)")
    void strangersCannotSeeTheBook() {
        assertThatThrownBy(() -> service.overview(TRIP, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC116, BR-43: an open expense can still be deleted after a confirmed payment; only closed rounds are locked")
    void openExpensesStayEditableAfterAPayment() {
        expense(1, 200_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L), LocalDateTime.now().minusDays(2));

        service.delete(TRIP, 1L, OWNER);

        verify(expenseRepository).delete(any());
    }


    // ------------------------------------------------------------------ W13: rounds (BR-43) and big groups (2.2)

    @Test
    @DisplayName("BR-43: an expense of a closed round cannot be edited or deleted (MSG101)")
    void anExpenseOfAClosedRoundIsLocked() {
        Expense e = expense(7L, 90_000, OWNER, Map.of(OWNER, 45_000L, BINH, 45_000L), LocalDateTime.of(2026, 11, 1, 9, 0));
        e.setSplitId(1L);

        assertThatThrownBy(() -> service.update(TRIP, 7L, OWNER, form(90_000, OWNER, OWNER, BINH)))
                .isInstanceOf(ExpenseRuleException.class).hasMessage(ExpenseMessages.MSG101_CLOSED);
        assertThatThrownBy(() -> service.delete(TRIP, 7L, OWNER))
                .isInstanceOf(ExpenseRuleException.class).hasMessage(ExpenseMessages.MSG101_CLOSED);
        assertThatThrownBy(() -> service.editForm(TRIP, 7L, OWNER)).isInstanceOf(ExpenseRuleException.class);
        verify(expenseRepository, never()).delete(any());
        assertThat(service.overview(TRIP, OWNER).expenses()).singleElement().extracting(ExpenseOverview.Row::locked).isEqualTo(true);
    }

    @Test
    @DisplayName("BR-43: balances still add up the closed and the open round; overview counts the open round")
    void balancesAddUpEveryRound() {
        expense(1L, 100_000, OWNER, Map.of(OWNER, 50_000L, BINH, 50_000L), LocalDateTime.of(2026, 11, 1, 9, 0)).setSplitId(1L);
        expense(2L, 40_000, BINH, Map.of(OWNER, 20_000L, BINH, 20_000L), LocalDateTime.of(2026, 11, 2, 9, 0));

        ExpenseOverview o = service.overview(TRIP, BINH);

        assertThat(o.myBalance()).isEqualTo(-30_000);   // -50.000 from round 1, +20.000 from the open round
        assertThat(o.openTotal()).isEqualTo(40_000);
        assertThat(o.openCount()).isEqualTo(1);
        assertThat(o.roundCount()).isEqualTo(1);
        assertThat(o.total()).isEqualTo(140_000);
    }

    @Test
    @DisplayName("2.2: 23 expenses give 3 pages of 10; a page out of range is clamped; totals cover every expense")
    void pagesOfTen() {
        for (long i = 1; i <= 23; i++) {
            expense(i, 1_000 * i, OWNER, Map.of(OWNER, 1_000 * i), LocalDateTime.of(2026, 11, 1, 9, 0));
        }

        ExpenseOverview first = service.overview(TRIP, OWNER, ExpenseFilter.none());
        ExpenseOverview last = service.overview(TRIP, OWNER, new ExpenseFilter(null, null, null, null, null, 99));

        assertThat(first.expenses()).hasSize(10);
        assertThat(first.paging().totalPages()).isEqualTo(3);
        assertThat(first.paging().hasPrev()).isFalse();
        assertThat(first.paging().hasNext()).isTrue();
        assertThat(last.paging().page()).isEqualTo(3);
        assertThat(last.expenses()).hasSize(3);
        assertThat(first.expenseCount()).isEqualTo(23);
        assertThat(first.total()).isEqualTo(276_000);
    }

    @Test
    @DisplayName("2.2: filters by category, payer, member who shares, round and text, all together")
    void filters() {
        Expense food = expense(1L, 60_000, OWNER, Map.of(OWNER, 30_000L, BINH, 30_000L), LocalDateTime.of(2026, 11, 1, 9, 0));
        food.setCategory(ExpenseCategory.FOOD);
        food.setDescription("Bún bò Huế");
        Expense taxi = expense(2L, 80_000, BINH, Map.of(BINH, 80_000L), LocalDateTime.of(2026, 11, 1, 9, 0));
        taxi.setCategory(ExpenseCategory.TRANSPORT);
        taxi.setSplitId(4L);

        assertThat(ids(new ExpenseFilter(ExpenseCategory.FOOD, null, null, null, null, 1))).containsExactly(1L);
        assertThat(ids(new ExpenseFilter(null, BINH, null, null, null, 1))).containsExactly(2L);
        assertThat(ids(new ExpenseFilter(null, null, OWNER, null, null, 1))).containsExactly(1L);
        assertThat(ids(new ExpenseFilter(null, null, null, "closed", null, 1))).containsExactly(2L);
        assertThat(ids(new ExpenseFilter(null, null, null, "open", null, 1))).containsExactly(1L);
        assertThat(ids(new ExpenseFilter(null, null, null, null, "  BÚN ", 1))).containsExactly(1L);
        assertThat(ids(new ExpenseFilter(ExpenseCategory.FOOD, BINH, null, null, null, 1))).isEmpty();
        ExpenseOverview o = service.overview(TRIP, OWNER, new ExpenseFilter(null, BINH, null, null, null, 1));
        assertThat(o.paging().matched()).isEqualTo(1);
        assertThat(o.paging().matchedTotal()).isEqualTo(80_000);
        assertThat(o.byCategory()).containsEntry(ExpenseCategory.FOOD, 60_000L).containsEntry(ExpenseCategory.TRANSPORT, 80_000L);
        assertThat(new ExpenseFilter(null, null, null, null, " ", 1).active()).isFalse();
    }

    private List<Long> ids(ExpenseFilter filter) {
        return service.overview(TRIP, OWNER, filter).expenses().stream().map(ExpenseOverview.Row::id).toList();
    }
}
