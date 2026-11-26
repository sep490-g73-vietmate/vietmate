package com.vietmate.groupplan.service.impl;

/** Messages of the group notes and checklist (R3 V.2: MSG02 required, MSG03 too long, MSG07 not allowed). */
public final class GroupPlanMessages {

    private GroupPlanMessages() {
    }

    public static final int MAX_NOTE_TITLE = 150;
    public static final int MAX_NOTE_CONTENT = 10_000;
    public static final int MAX_ITEM_NAME = 200;

    public static final String MSG02_NOTE_TITLE = "Vui lòng nhập tiêu đề ghi chú.";
    public static final String MSG02_NOTE_CONTENT = "Vui lòng nhập nội dung ghi chú.";
    public static final String MSG02_ITEM_NAME = "Vui lòng nhập tên mục cần mang.";
    public static final String MSG03_NOTE_TITLE = "Tiêu đề tối đa " + MAX_NOTE_TITLE + " ký tự.";
    public static final String MSG03_NOTE_CONTENT = "Nội dung tối đa " + MAX_NOTE_CONTENT + " ký tự.";
    public static final String MSG03_ITEM_NAME = "Tên mục tối đa " + MAX_ITEM_NAME + " ký tự.";
    public static final String MSG07_NOT_ALLOWED = "Bạn không có quyền thực hiện thao tác này.";
    public static final String DR34_NOT_MEMBER = "Chỉ giao được cho thành viên đang tham gia chuyến đi.";
    /** UC094: an item somebody already took is not given to another person. */
    public static final String UC094_TAKEN = "Mục này đã có người nhận mang theo.";
    public static final String UC094_CHOOSE_MEMBER = "Hãy chọn thành viên phụ trách mục này.";
    public static final String UC094_NOT_YOURS = "Bạn không phụ trách mục này.";

    /** Trimmed text; required (MSG02) and at most {@code max} characters (MSG03). */
    static String required(String value, int max, String msgRequired, String msgTooLong) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) {
            throw new com.vietmate.groupplan.service.GroupPlanRuleException(msgRequired);
        }
        if (v.length() > max) {
            throw new com.vietmate.groupplan.service.GroupPlanRuleException(msgTooLong);
        }
        return v;
    }
}
