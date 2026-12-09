package com.vietmate.expense.service;

import com.vietmate.account.entity.User;
import com.vietmate.account.repository.UserRepository;
import com.vietmate.common.exception.NotFoundException;
import com.vietmate.expense.dto.SplitDetail;
import com.vietmate.expense.dto.SplitHistory;
import com.vietmate.expense.entity.Expense;
import com.vietmate.expense.entity.ExpenseShare;
import com.vietmate.expense.entity.ExpenseSplit;
import com.vietmate.expense.repository.ExpenseRepository;
import com.vietmate.expense.repository.ExpenseSplitRepository;
import com.vietmate.expense.repository.TripMemberLookup;
import com.vietmate.expense.service.impl.ExpenseSplitServiceImpl;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.member.entity.MemberStatus;
import com.vietmate.member.entity.TripMember;
import com.vietmate.member.entity.TripRole;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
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
import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC165 – UC167, BR-42, BR-43 (W13-2.1). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExpenseSplitServiceImplTest {

    private static final Long TRIP = 10L;
    private static final Long OWNER = 1L;   // An
    private static final Long BINH = 2L;
    private static final Long CHI = 3L;     // left the trip
    private static final Long STRANGER = 9L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 20, 0);

    @Mock ExpenseSplitRepository splitRepository;
    @Mock ExpenseRepository expenseRepository;
    @Mock TripRepository tripRepository;
    @Mock TripMemberLookup memberLookup;
    @Mock TripPermissionService permissionService;
    @Mock UserRepository userRepository;
    @Mock NotificationService notificationService;

    private ExpenseSplitServiceImpl service;
    private final List<Expense> expenses = new ArrayList<>();
    private final List<ExpenseSplit> splits = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new ExpenseSplitServiceImpl(splitRepository, expenseRepository, tripRepository, memberLookup,
                permissionService, userRepository, notificationService, Optional.of(clock));
        Trip trip = new Trip();
        trip.setId(TRIP);
        trip.setTitle("Đà Lạt");
        when(tripRepository.findById(TRIP)).thenReturn(Optional.of(trip));
        when(permissionService.isOwner(TRIP, OWNER)).thenReturn(true);
        doThrow(new AccessDeniedException("owner only")).when(permissionService).requireOwner(eq(TRIP), AdditionalMatchers.not(eq(OWNER)));
        doThrow(new AccessDeniedException("members only")).when(permissionService).requireMember(TRIP, STRANGER);
        TripMember chi = new TripMember(TRIP, CHI, TripRole.MEMBER);
        chi.setStatus(MemberStatus.LEFT);
        when(memberLookup.findAllOfTrip(TRIP)).thenReturn(List.of(
                new TripMember(TRIP, OWNER, TripRole.OWNER), new TripMember(TRIP, BINH, TripRole.MEMBER), chi));
        when(userRepository.findAllById(any())).thenReturn(List.of(user(OWNER, "An"), user(BINH, "Bình"), user(CHI, "Chi")));
        when(expenseRepository.findByTripIdOrderByExpenseDateDescIdDesc(TRIP)).thenReturn(expenses);
        when(splitRepository.findByTripIdOrderByRoundNoDesc(TRIP)).thenAnswer(inv -> splits.stream()
                .sorted(Comparator.comparingInt(ExpenseSplit::getRoundNo).reversed()).toList());
        when(splitRepository.findTopByTripIdOrderByRoundNoDesc(TRIP)).thenAnswer(inv -> splits.stream()
                .max(Comparator.comparingInt(ExpenseSplit::getRoundNo)));
        when(splitRepository.findByIdAndTripId(anyLong(), eq(TRIP))).thenAnswer(inv -> splits.stream()
                .filter(s -> s.getId().equals(inv.getArgument(0))).findFirst());
        when(splitRepository.save(any())).thenAnswer(inv -> {
            ExpenseSplit s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(70L + splits.size());
                splits.add(s);
            }
            return s;
        });
    }

    private static User user(Long id, String name) {
        User u = new User("u" + id + "@vm.vn", "u" + id, name, "x");
        u.setId(id);
        return u;
    }

    private Expense expense(long id, long amount, Long payer, Map<Long, Long> parts, LocalDate date, Long splitId) {
        Expense e = new Expense();
        e.setId(id);
        e.setTripId(TRIP);
        e.setPayerId(payer);
        e.setDescription("Khoản " + id);
        e.setAmount(BigDecimal.valueOf(amount));
        e.setExpenseDate(date);
        e.setSplitId(splitId);
        e.replaceShares(parts.entrySet().stream().map(x -> new ExpenseShare(x.getKey(), BigDecimal.valueOf(x.getValue()))).toList());
        expenses.add(e);
        return e;
    }

    @Test
    @DisplayName("UC165, BR-42: closing round 1 copies total, count and dates, locks the open expenses and tells the members")
    void ownerClosesTheFirstRound() {
        Expense a = expense(1L, 300_000, OWNER, Map.of(OWNER, 150_000L, BINH, 150_000L), LocalDate.of(2026, 12, 1), null);
        Expense b = expense(2L, 100_000, BINH, Map.of(OWNER, 50_000L, BINH, 50_000L), LocalDate.of(2026, 12, 3), null);

        int round = service.close(TRIP, OWNER, "  Ngày 1 – 3 ");

        assertThat(round).isEqualTo(1);
        ExpenseSplit s = splits.get(0);
        assertThat(s.getRoundNo()).isEqualTo(1);
        assertThat(s.getTotalAmount()).isEqualByComparingTo("400000");
        assertThat(s.getExpenseCount()).isEqualTo(2);
        assertThat(s.getFromDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(s.getToDate()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(s.getNote()).isEqualTo("Ngày 1 – 3");
        assertThat(s.getClosedBy()).isEqualTo(OWNER);
        assertThat(s.getClosedAt()).isEqualTo(NOW);
        assertThat(a.getSplitId()).isEqualTo(s.getId());
        assertThat(b.getSplitId()).isEqualTo(s.getId());
        verify(expenseRepository).saveAll(List.of(a, b));
        verify(notificationService).notifyAll(eq(List.of(BINH)), eq(NotificationType.EXPENSE), eq("Đã chốt sổ đợt 1"), anyString(),
                eq("/trips/10/group/expenses/splits/" + s.getId()));
    }

    @Test
    @DisplayName("UC165, BR-42: the next round gets number 2 and takes only the expenses that are still open")
    void secondRoundTakesOnlyOpenExpenses() {
        ExpenseSplit first = new ExpenseSplit();
        first.setId(5L);
        first.setRoundNo(1);
        splits.add(first);
        Expense old = expense(1L, 300_000, OWNER, Map.of(OWNER, 300_000L), LocalDate.of(2026, 12, 1), 5L);
        Expense fresh = expense(2L, 50_000, OWNER, Map.of(OWNER, 25_000L, BINH, 25_000L), LocalDate.of(2026, 12, 4), null);

        assertThat(service.close(TRIP, OWNER, null)).isEqualTo(2);

        ExpenseSplit second = splits.get(1);
        assertThat(second.getExpenseCount()).isEqualTo(1);
        assertThat(second.getTotalAmount()).isEqualByComparingTo("50000");
        assertThat(second.getNote()).isNull();
        assertThat(old.getSplitId()).isEqualTo(5L);
        assertThat(fresh.getSplitId()).isEqualTo(second.getId());
    }

    @Test
    @DisplayName("UC165, BR-42: nothing open to close gives MSG107; nothing is saved")
    void emptyRoundCannotBeClosed() {
        expense(1L, 300_000, OWNER, Map.of(OWNER, 300_000L), LocalDate.of(2026, 12, 1), 5L);

        assertThatThrownBy(() -> service.close(TRIP, OWNER, null))
                .isInstanceOf(ExpenseRuleException.class).hasMessage(ExpenseMessages.MSG107_NOTHING_TO_CLOSE);
        verify(splitRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("UC165, BR-42: only the Trip Owner closes the books (MSG07, 403)")
    void onlyTheOwnerCloses() {
        expense(1L, 100_000, OWNER, Map.of(OWNER, 100_000L), LocalDate.of(2026, 12, 1), null);

        assertThatThrownBy(() -> service.close(TRIP, BINH, null)).isInstanceOf(AccessDeniedException.class);
        verify(splitRepository, never()).save(any());
    }

    @Test
    @DisplayName("UC165: a note over 255 characters is refused")
    void noteTooLong() {
        expense(1L, 100_000, OWNER, Map.of(OWNER, 100_000L), LocalDate.of(2026, 12, 1), null);

        assertThatThrownBy(() -> service.close(TRIP, OWNER, "x".repeat(256))).isInstanceOf(ExpenseRuleException.class);
    }

    @Test
    @DisplayName("UC166: the history lists rounds newest first with the open round; only the owner can close")
    void historyNewestFirst() {
        expense(1L, 300_000, OWNER, Map.of(OWNER, 300_000L), LocalDate.of(2026, 12, 1), null);
        service.close(TRIP, OWNER, null);
        expense(2L, 80_000, BINH, Map.of(BINH, 80_000L), LocalDate.of(2026, 12, 4), null);
        service.close(TRIP, OWNER, "Đợt sau");
        expense(3L, 20_000, BINH, Map.of(BINH, 20_000L), LocalDate.of(2026, 12, 5), null);

        SplitHistory h = service.history(TRIP, BINH);

        assertThat(h.rounds()).extracting(SplitHistory.Round::roundNo).containsExactly(2, 1);
        assertThat(h.rounds().get(0).closedByName()).isEqualTo("An");
        assertThat(h.closedTotal()).isEqualTo(380_000);
        assertThat(h.openTotal()).isEqualTo(20_000);
        assertThat(h.openCount()).isEqualTo(1);
        assertThat(h.isOwner()).isFalse();
        assertThat(h.canClose()).isFalse();
        assertThat(service.history(TRIP, OWNER).canClose()).isTrue();
    }

    @Test
    @DisplayName("UC166: someone outside the trip is refused (403)")
    void strangerCannotSeeHistory() {
        assertThatThrownBy(() -> service.history(TRIP, STRANGER)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.detail(TRIP, 1L, STRANGER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("UC167: a round shows paid, own part and net per member and the transfers that settle the round")
    void detailOfARound() {
        expense(1L, 300_000, OWNER, Map.of(OWNER, 100_000L, BINH, 100_000L, CHI, 100_000L), LocalDate.of(2026, 12, 1), null);
        expense(2L, 60_000, BINH, Map.of(OWNER, 30_000L, BINH, 30_000L), LocalDate.of(2026, 12, 2), null);
        service.close(TRIP, OWNER, null);
        expense(3L, 999_000, BINH, Map.of(BINH, 999_000L), LocalDate.of(2026, 12, 5), null);   // open round: not in the detail
        Long splitId = splits.get(0).getId();

        SplitDetail d = service.detail(TRIP, splitId, BINH);

        assertThat(d.round().roundNo()).isEqualTo(1);
        assertThat(d.expenses()).extracting(r -> r.id()).containsExactlyInAnyOrder(1L, 2L);
        assertThat(d.expenses()).allMatch(r -> r.locked());
        Map<Long, Long> net = new HashMap<>();
        d.members().forEach(m -> net.put(m.userId(), m.net()));
        assertThat(net).containsEntry(OWNER, 170_000L).containsEntry(BINH, -70_000L).containsEntry(CHI, -100_000L);
        assertThat(net.values().stream().mapToLong(Long::longValue).sum()).isZero();
        assertThat(d.members().get(0).name()).isEqualTo("Chi");   // owes the most first
        assertThat(d.transfers()).extracting(t -> t.fromId() + "->" + t.toId() + ":" + t.amount())
                .containsExactly("3->1:100000", "2->1:70000");
    }

    @Test
    @DisplayName("UC167: a round of another trip is not found (404)")
    void roundOfAnotherTrip() {
        assertThatThrownBy(() -> service.detail(TRIP, 404L, OWNER)).isInstanceOf(NotFoundException.class);
    }
}
