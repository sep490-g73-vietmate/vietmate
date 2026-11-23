package com.vietmate.discovery.service;

/**
 * Messages of FE-05 (R3 V.2). The SRS gives them in English; the pages are Vietnamese, so they are translated here
 * keeping the same meaning. {@code {name}} style parts are filled in by {@link #msg90Accepted(String)}.
 */
public final class DiscoveryMessages {

    private DiscoveryMessages() {
    }

    public static final String MSG01_NO_RESULTS = "Không tìm thấy kết quả phù hợp.";
    public static final String MSG03_MESSAGE_TOO_LONG = "Lời nhắn tối đa 500 ký tự.";
    public static final String MSG04_DATES = "Khoảng ngày không hợp lệ: ngày bắt đầu phải trước hoặc bằng ngày kết thúc.";
    public static final String MSG04_BUDGET = "Khoảng ngân sách không hợp lệ: ngân sách tối thiểu không được lớn hơn tối đa và không được âm.";
    public static final String MSG04_RATING = "Điểm đánh giá tối thiểu không hợp lệ: chọn từ 0 đến 5.";
    public static final String MSG05_SAVED = "Đã lưu thành công.";
    public static final String MSG09_CANCEL = "Bạn có chắc chắn muốn rút yêu cầu tham gia này?";
    public static final String MSG09_REJECT = "Bạn có chắc chắn muốn từ chối yêu cầu này?";
    public static final String MSG86_SENT = "Đã gửi yêu cầu tham gia tới trưởng nhóm.";
    public static final String MSG87_NOT_ACCEPTING = "Chuyến đi này không còn nhận thành viên mới.";
    public static final String MSG88_ALREADY = "Bạn đã ở trong chuyến đi này hoặc đang có yêu cầu chờ duyệt.";
    public static final String MSG89_CANCELLED = "Đã rút yêu cầu tham gia.";
    public static final String MSG91_FULL = "Chuyến đi đã hết chỗ trống.";
    public static final String MSG92_HANDLED = "Mục này đã được xử lý. Danh sách đã được tải lại.";
    public static final String MSG93_FAVOURITE_ADDED = "Đã thêm chuyến đi vào yêu thích.";
    public static final String MSG94_FAVOURITE_REMOVED = "Đã bỏ chuyến đi khỏi yêu thích.";
    public static final String MSG95_NO_FAVOURITES = "Bạn chưa có chuyến đi yêu thích nào.";

    /** MSG90 "{name} has been accepted." */
    public static String msg90Accepted(String name) {
        return "Đã chấp nhận " + (name == null || name.isBlank() ? "yêu cầu" : name) + ".";
    }
}
