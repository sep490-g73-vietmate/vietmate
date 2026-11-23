package com.vietmate.groupplan.dto;

import java.time.LocalDateTime;
import java.util.List;

/** What SCR-29 Checklist & Notes shows (UC077, UC091). */
public final class GroupBoardViews {

    private GroupBoardViews() {
    }

    /** @param canManage the viewer wrote the note or is the Trip Owner: may edit and delete (GBR-02) */
    public record Note(Long id, String title, String content, Long authorId, String authorName,
                       LocalDateTime updatedAt, boolean canManage) {
    }

    /**
     * @param assigneeId   null when not assigned or the assignee is no longer an ACTIVE member ("Chưa giao")
     * @param canManage    the viewer added the item or is the Trip Owner: may rename, assign and delete (GBR-02)
     */
    /**
     * @param canManage   creator or Trip Owner: rename and delete (BR-02)
     * @param canClaim    nobody is in charge: the viewer may take it ("Nhận", UC094)
     * @param canRelease  the viewer is in charge: may give it back ("Bỏ nhận")
     * @param canDesignate Trip Owner and nobody is in charge: may name a member (UC094)
     */
    public record Item(Long id, String name, boolean completed, Long assigneeId, String assigneeName,
                       Long creatorId, String creatorName, boolean canManage, boolean canClaim, boolean canRelease,
                       boolean canDesignate) {
    }

    public record Member(Long id, String name) {
    }

    public record Checklist(List<Item> items, long done, long total) {

        /** "x/y mục đã xong". */
        public String progressLabel() {
            return done + "/" + total + " mục đã xong";
        }

        public int percent() {
            return total == 0 ? 0 : (int) Math.round(done * 100.0 / total);
        }
    }

    public record Page(Long tripId, String tripTitle, Long viewerId, List<Note> notes, Checklist checklist,
                       List<Member> members) {
    }
}
