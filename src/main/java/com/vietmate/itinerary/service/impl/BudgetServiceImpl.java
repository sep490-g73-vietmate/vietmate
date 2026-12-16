package com.vietmate.itinerary.service.impl;

import com.vietmate.itinerary.dto.BudgetView;
import com.vietmate.itinerary.entity.BudgetCategory;
import com.vietmate.itinerary.entity.BudgetItem;
import com.vietmate.itinerary.entity.Trip;
import com.vietmate.itinerary.entity.TripStatus;
import com.vietmate.itinerary.repository.BudgetItemRepository;
import com.vietmate.itinerary.repository.TripRepository;
import com.vietmate.itinerary.service.BudgetService;
import com.vietmate.itinerary.service.ItineraryRuleException;
import com.vietmate.member.service.TripPermissionService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** UC102: planned amount per category, compared with the group expenses of the same category (DR-35, rule 17). */
@Service
public class BudgetServiceImpl implements BudgetService {

    static final BigDecimal MAX = new BigDecimal("999999999999");

    private final BudgetItemRepository items;
    private final TripRepository trips;
    private final TripPermissionService permissions;

    public BudgetServiceImpl(BudgetItemRepository items, TripRepository trips, TripPermissionService permissions) {
        this.items = items;
        this.trips = trips;
        this.permissions = permissions;
    }

    @Override
    @Transactional(readOnly = true)
    public BudgetView view(Long tripId, Long userId, Map<String, Long> actual) {
        permissions.requireMember(tripId, userId);
        Trip trip = trip(tripId);
        Map<BudgetCategory, Long> planned = new EnumMap<>(BudgetCategory.class);
        for (BudgetItem i : items.findByTripId(tripId)) {
            planned.put(i.getCategory(), i.getPlannedAmount().longValue());
        }
        List<BudgetView.Line> lines = new ArrayList<>();
        for (BudgetCategory c : BudgetCategory.values()) {
            long spent = actual == null ? 0 : actual.getOrDefault(c.name(), 0L);
            lines.add(new BudgetView.Line(c, planned.getOrDefault(c, 0L), spent));
        }
        int party = trip.getPartySize() == null ? 1 : trip.getPartySize();
        Long group = trip.getBudget() == null ? null : trip.getBudget().longValue();
        boolean canEdit = permissions.isOwner(tripId, userId) && trip.getStatus() != TripStatus.COMPLETED;
        return new BudgetView(tripId, trip.getTitle(), canEdit, party, group, lines);
    }

    @Override
    @Transactional
    public void save(Long tripId, Long userId, Map<BudgetCategory, String> amounts) {
        permissions.requireOwner(tripId, userId);
        if (trip(tripId).getStatus() == TripStatus.COMPLETED) {
            throw new ItineraryRuleException("Chuyến đi đã kết thúc, không thể thay đổi ngân sách.");
        }
        Map<BudgetCategory, BigDecimal> parsed = new EnumMap<>(BudgetCategory.class);
        for (BudgetCategory c : BudgetCategory.values()) {
            parsed.put(c, parse(c, amounts == null ? null : amounts.get(c)));
        }
        Map<BudgetCategory, BudgetItem> existing = new EnumMap<>(BudgetCategory.class);
        for (BudgetItem i : items.findByTripId(tripId)) {
            existing.put(i.getCategory(), i);
        }
        for (BudgetCategory c : BudgetCategory.values()) {
            BigDecimal amount = parsed.get(c);
            BudgetItem row = existing.get(c);
            if (amount.signum() == 0) {
                if (row != null) {
                    items.delete(row);
                }
            } else if (row == null) {
                items.save(new BudgetItem(tripId, c, amount));
            } else {
                row.setPlannedAmount(amount);
                items.save(row);
            }
        }
    }

    private static BigDecimal parse(BudgetCategory c, String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            return BigDecimal.ZERO;
        }
        // DEF-70: only strip separators when formatted as valid thousands groups (e.g. 500.000, 1,200,000, 500 000)
        boolean validNumber = trimmed.matches("[0-9]{1,12}")
                || trimmed.matches("[0-9]{1,3}(\\.[0-9]{3})+")
                || trimmed.matches("[0-9]{1,3}(,[0-9]{3})+")
                || trimmed.matches("[0-9]{1,3}( [0-9]{3})+");
        if (!validNumber) {
            throw new ItineraryRuleException("Số tiền dự kiến của mục \"" + c.label() + "\" phải là số nguyên đồng (VD: 500000 hoặc 500.000), không nhập số thập phân.");
        }
        String s = trimmed.replace(".", "").replace(",", "").replace(" ", "");
        if (s.length() > 12) {
            throw new ItineraryRuleException("Số tiền dự kiến của mục \"" + c.label() + "\" tối đa 12 chữ số.");
        }
        BigDecimal v = new BigDecimal(s);
        if (v.compareTo(MAX) > 0) {
            throw new ItineraryRuleException("Số tiền dự kiến của mục \"" + c.label() + "\" quá lớn.");
        }
        return v;
    }

    private Trip trip(Long tripId) {
        return trips.findById(tripId).orElseThrow(() -> new NoSuchElementException("Trip " + tripId + " not found"));
    }
}
