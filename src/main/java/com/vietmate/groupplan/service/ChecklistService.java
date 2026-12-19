package com.vietmate.groupplan.service;

import com.vietmate.groupplan.dto.GroupBoardViews;

import java.util.List;

/**
 * Packing checklist of a trip (SCR-29, UC091 – UC096). Owner: Tỉnh, module keeper: Long.
 * <ul>
 *   <li>Only ACTIVE members see and add items (DR-50); any of them may tick an item done.</li>
 *   <li>Only the creator of the item or the Trip Owner renames, assigns and deletes it (GBR-02).</li>
 *   <li>The person in charge must be an ACTIVE member (DR-34) and is told; null takes the assignment away.
 *       Items of a member who left show as not assigned.</li>
 * </ul>
 */
public interface ChecklistService {

    /** UC091: the items in the order they were added, with "x/y mục đã xong". */
    GroupBoardViews.Checklist checklist(Long tripId, Long userId);

    /** ACTIVE members, for the "person in charge" list. */
    List<GroupBoardViews.Member> members(Long tripId, Long userId);

    /** UC092: name required, at most 200 characters. Returns the new item id. */
    Long add(Long tripId, Long userId, String name);

    /** UC093. */
    void rename(Long tripId, Long itemId, Long userId, String name);

    /**
     * UC094 (17/11 comment): the Trip Owner names an ACTIVE member for an item nobody has taken yet; an item someone
     * already took is not given to another person. The member named is told.
     */
    void assign(Long tripId, Long itemId, Long userId, Long assigneeId);

    /** UC094: an ACTIVE member takes an item nobody has taken ("Nhận"), to bring it themselves. */
    void claim(Long tripId, Long itemId, Long userId);

    /** UC094: the member in charge gives the item back ("Bỏ nhận"); it shows "Chưa giao" again. */
    void release(Long tripId, Long itemId, Long userId);

    /** UC095: done / not done. Returns the new state. */
    boolean toggleDone(Long tripId, Long itemId, Long userId);

    /** UC096 (the page asks MSG09 first). */
    void delete(Long tripId, Long itemId, Long userId);
}
