package com.vietmate.itinerary.service;

import com.vietmate.itinerary.dto.BudgetView;
import com.vietmate.itinerary.entity.BudgetCategory;
import com.vietmate.itinerary.entity.BudgetItem;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.BudgetItemRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.impl.BudgetServiceImpl;
import com.vietmate.member.service.TripPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/** UC102 Set Budget per Category (DR-35, BR-02). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BudgetServiceImplTest {

    private static final Long TRIP = 3L, OWNER = 2L, MEMBER = 4L;

    @Mock BudgetItemRepository items;
    @Mock TripRepository trips;
    @Mock TripPermissionService permissions;

    private BudgetServiceImpl service;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new BudgetServiceImpl(items, trips, permissions);
        trip = new Trip();
        trip.setId(TRIP);
        trip.setOwnerId(OWNER);
        trip.setTitle("Hà Giang");
        trip.setBudget(new BigDecimal("12000000"));
        trip.setPartySize((byte) 4);
        when(trips.findById(TRIP)).thenReturn(Optional.of(trip));
        when(permissions.isOwner(TRIP, OWNER)).thenReturn(true);
        doThrow(new AccessDeniedException("not owner")).when(permissions).requireOwner(TRIP, MEMBER);
    }

    private static Map<BudgetCategory, String> amounts(String food, String transport) {
        Map<BudgetCategory, String> m = new EnumMap<>(BudgetCategory.class);
        m.put(BudgetCategory.FOOD, food);
        m.put(BudgetCategory.TRANSPORT, transport);
        return m;
    }

    @Test
    void viewShowsPlannedAndActualForEveryCategory() {
        when(items.findByTripId(TRIP)).thenReturn(List.of(new BudgetItem(TRIP, BudgetCategory.FOOD, new BigDecimal("4000000"))));
        BudgetView v = service.view(TRIP, MEMBER, Map.of("FOOD", 4500000L, "TICKET", 300000L));
        assertThat(v.lines()).hasSize(5);
        BudgetView.Line food = v.lines().get(0);
        assertThat(food.planned()).isEqualTo(4000000);
        assertThat(food.actual()).isEqualTo(4500000);
        assertThat(food.over()).isTrue();
        assertThat(v.plannedTotal()).isEqualTo(4000000);
        assertThat(v.actualTotal()).isEqualTo(4800000);
        assertThat(v.plannedPerPerson()).isEqualTo(1000000);
        assertThat(v.canEdit()).isFalse();
        assertThat(service.view(TRIP, OWNER, Map.of()).canEdit()).isTrue();
        verify(permissions).requireMember(TRIP, MEMBER);
    }

    @Test
    void ownerSavesAddsUpdatesAndRemovesCategories() {
        BudgetItem transport = new BudgetItem(TRIP, BudgetCategory.TRANSPORT, new BigDecimal("1000000"));
        BudgetItem ticket = new BudgetItem(TRIP, BudgetCategory.TICKET, new BigDecimal("500000"));
        when(items.findByTripId(TRIP)).thenReturn(List.of(transport, ticket));
        service.save(TRIP, OWNER, amounts("3.000.000", "2500000"));
        verify(items).save(argThat(i -> i.getCategory() == BudgetCategory.FOOD && i.getPlannedAmount().longValue() == 3000000));
        assertThat(transport.getPlannedAmount()).isEqualByComparingTo("2500000");
        verify(items).delete(ticket);
    }

    @Test
    void onlyTheOwnerSavesAndNotAfterTheTrip() {
        assertThatThrownBy(() -> service.save(TRIP, MEMBER, amounts("1", null))).isInstanceOf(AccessDeniedException.class);
        trip.setStatus(TripStatus.COMPLETED);
        assertThatThrownBy(() -> service.save(TRIP, OWNER, amounts("1", null))).isInstanceOf(ItineraryRuleException.class);
        assertThat(service.view(TRIP, OWNER, Map.of()).canEdit()).isFalse();
        verify(items, never()).save(any());
    }

    @Test
    void amountsMustBeWholeNonNegativeNumbersOfAtMost12Digits() {
        assertThatThrownBy(() -> service.save(TRIP, OWNER, amounts("-5", null))).isInstanceOf(ItineraryRuleException.class);
        assertThatThrownBy(() -> service.save(TRIP, OWNER, amounts("12.5abc", null))).isInstanceOf(ItineraryRuleException.class);
        assertThatThrownBy(() -> service.save(TRIP, OWNER, amounts("1234567890123", null))).isInstanceOf(ItineraryRuleException.class);
        service.save(TRIP, OWNER, amounts("999999999999", ""));
        verify(items).save(argThat(i -> i.getPlannedAmount().compareTo(new BigDecimal("999999999999")) == 0));
    }
}
