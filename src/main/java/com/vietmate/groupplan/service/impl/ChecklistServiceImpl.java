package com.vietmate.groupplan.service.impl;

import com.vietmate.common.exception.NotFoundException;
import com.vietmate.groupplan.dto.GroupBoardViews;
import com.vietmate.groupplan.entity.ChecklistItem;
import com.vietmate.groupplan.repository.ChecklistItemRepository;
import com.vietmate.groupplan.service.ChecklistService;
import com.vietmate.groupplan.service.GroupPlanRuleException;
import com.vietmate.itinerary.dto.TripBrief;
import com.vietmate.itinerary.service.ItineraryService;
import com.vietmate.member.dto.MemberView;
import com.vietmate.member.service.CurrentUserService;
import com.vietmate.member.service.TripMemberService;
import com.vietmate.member.service.TripPermissionService;
import com.vietmate.notification.entity.NotificationType;
import com.vietmate.notification.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static com.vietmate.groupplan.service.impl.GroupPlanMessages.*;

/** Packing checklist (SCR-29, UC091 – UC096). Owner: Tỉnh. Permissions are checked here, not only by hiding buttons. */
@Service
public class ChecklistServiceImpl implements ChecklistService {

    private final ChecklistItemRepository itemRepository;
    private final TripPermissionService permissionService;
    private final TripMemberService memberService;
    private final CurrentUserService currentUserService;
    private final ItineraryService itineraryService;
    private final NotificationService notificationService;

    public ChecklistServiceImpl(ChecklistItemRepository itemRepository, TripPermissionService permissionService,
                                TripMemberService memberService, CurrentUserService currentUserService,
                                ItineraryService itineraryService, NotificationService notificationService) {
        this.itemRepository = itemRepository;
        this.permissionService = permissionService;
        this.memberService = memberService;
        this.currentUserService = currentUserService;
        this.itineraryService = itineraryService;
        this.notificationService = notificationService;
    }

    // ------------------------------------------------------------------ UC091 view

    @Override
    @Transactional(readOnly = true)
    public GroupBoardViews.Checklist checklist(Long tripId, Long userId) {
        permissionService.requireMember(tripId, userId);
        boolean owner = permissionService.isOwner(tripId, userId);
        Map<Long, String> active = memberService.list(tripId, userId).stream()
                .collect(Collectors.toMap(MemberView::userId, MemberView::fullName, (a, b) -> a, LinkedHashMap::new));
        Map<Long, String> others = new HashMap<>();

        List<GroupBoardViews.Item> items = itemRepository.findByTripIdOrderByCreatedAtAscIdAsc(tripId).stream().map(i -> {
            // A member who left is no longer in charge: the item shows "Chưa giao"
            Long assignee = i.getAssignedTo() != null && active.containsKey(i.getAssignedTo()) ? i.getAssignedTo() : null;
            String creator = active.containsKey(i.getCreatedBy()) ? active.get(i.getCreatedBy())
                    : others.computeIfAbsent(i.getCreatedBy(), this::name);
            return new GroupBoardViews.Item(i.getId(), i.getItemName(), i.isCompleted(), assignee,
                    assignee == null ? null : active.get(assignee), i.getCreatedBy(), creator,
                    owner || i.getCreatedBy().equals(userId),
                    assignee == null, userId.equals(assignee), owner && assignee == null);
        }).toList();
        long done = items.stream().filter(GroupBoardViews.Item::completed).count();
        return new GroupBoardViews.Checklist(items, done, items.size());
    }

    @Override
    @Transactional(readOnly = true)
    public List<GroupBoardViews.Member> members(Long tripId, Long userId) {
        return memberService.list(tripId, userId).stream()
                .map(m -> new GroupBoardViews.Member(m.userId(), m.fullName())).toList();
    }

    // ------------------------------------------------------------------ UC092, UC093

    @Override
    @Transactional
    public Long add(Long tripId, Long userId, String name) {
        permissionService.requireMember(tripId, userId);
        return itemRepository.save(new ChecklistItem(tripId, userId, itemName(name))).getId();
    }

    @Override
    @Transactional
    public void rename(Long tripId, Long itemId, Long userId, String name) {
        ChecklistItem item = managed(tripId, itemId, userId);
        item.setItemName(itemName(name));
        itemRepository.save(item);
    }

    // ------------------------------------------------------------------ UC094 take, give back, name a member

    @Override
    @Transactional
    public void claim(Long tripId, Long itemId, Long userId) {
        permissionService.requireMember(tripId, userId);
        ChecklistItem item = find(tripId, itemId);
        if (userId.equals(item.getAssignedTo())) {
            return;
        }
        if (inCharge(tripId, item) != null) {
            throw new GroupPlanRuleException(UC094_TAKEN);
        }
        item.setAssignedTo(userId);
        itemRepository.save(item);
    }

    @Override
    @Transactional
    public void release(Long tripId, Long itemId, Long userId) {
        permissionService.requireMember(tripId, userId);
        ChecklistItem item = find(tripId, itemId);
        if (!userId.equals(item.getAssignedTo())) {
            throw new GroupPlanRuleException(UC094_NOT_YOURS);
        }
        item.setAssignedTo(null);
        itemRepository.save(item);
    }

    @Override
    @Transactional
    public void assign(Long tripId, Long itemId, Long userId, Long assigneeId) {
        permissionService.requireMember(tripId, userId);
        if (!permissionService.isOwner(tripId, userId)) {
            throw new GroupPlanRuleException(MSG07_NOT_ALLOWED);   // only the Trip Owner names somebody (BR-02)
        }
        ChecklistItem item = find(tripId, itemId);
        if (assigneeId == null) {
            throw new GroupPlanRuleException(UC094_CHOOSE_MEMBER);
        }
        if (!permissionService.isActiveMember(tripId, assigneeId)) {
            throw new GroupPlanRuleException(DR34_NOT_MEMBER);
        }
        if (Objects.equals(item.getAssignedTo(), assigneeId)) {
            return;
        }
        if (inCharge(tripId, item) != null) {
            throw new GroupPlanRuleException(UC094_TAKEN);   // somebody took it: not given to another person
        }
        item.setAssignedTo(assigneeId);
        itemRepository.save(item);
        if (assigneeId != null && !assigneeId.equals(userId)) {
            notificationService.notify(assigneeId, NotificationType.CHECKLIST, "Bạn được giao một việc chuẩn bị",
                    name(userId) + " giao cho bạn mục \"" + shorten(item.getItemName()) + "\" trong checklist chuyến "
                            + tripTitle(tripId) + ".",
                    "/trips/" + tripId + "/group/checklist");
        }
    }

    // ------------------------------------------------------------------ UC095, UC096

    @Override
    @Transactional
    public boolean toggleDone(Long tripId, Long itemId, Long userId) {
        permissionService.requireMember(tripId, userId);
        ChecklistItem item = find(tripId, itemId);
        item.setCompleted(!item.isCompleted());
        itemRepository.save(item);
        return item.isCompleted();
    }

    @Override
    @Transactional
    public void delete(Long tripId, Long itemId, Long userId) {
        itemRepository.delete(managed(tripId, itemId, userId));
    }

    // ------------------------------------------------------------------ helpers

    /** The member in charge, or null when nobody is or they left the trip (the item then shows "Chưa giao"). */
    private Long inCharge(Long tripId, ChecklistItem item) {
        Long a = item.getAssignedTo();
        return a != null && permissionService.isActiveMember(tripId, a) ? a : null;
    }

    private ChecklistItem find(Long tripId, Long itemId) {
        return itemRepository.findByIdAndTripId(itemId, tripId).orElseThrow(() -> new NotFoundException("Checklist item " + itemId));
    }

    /** ACTIVE member, the item of this trip, and its creator or the Trip Owner (GBR-02). */
    private ChecklistItem managed(Long tripId, Long itemId, Long userId) {
        permissionService.requireMember(tripId, userId);
        ChecklistItem item = find(tripId, itemId);
        if (!item.getCreatedBy().equals(userId) && !permissionService.isOwner(tripId, userId)) {
            throw new GroupPlanRuleException(MSG07_NOT_ALLOWED);
        }
        return item;
    }

    private static String itemName(String name) {
        return required(name, MAX_ITEM_NAME, MSG02_ITEM_NAME, MSG03_ITEM_NAME);
    }

    private static String shorten(String s) {
        return s.length() > 120 ? s.substring(0, 117) + "..." : s;
    }

    private String name(Long userId) {
        try {
            return currentUserService.brief(userId).fullName();
        } catch (RuntimeException e) {
            return "Thành viên";
        }
    }

    private String tripTitle(Long tripId) {
        TripBrief t = itineraryService.brief(tripId);
        return t != null && t.title() != null ? t.title() : "#" + tripId;
    }
}
