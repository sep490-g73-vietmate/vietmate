package com.vietmate.ai.entity;

/**
 * Transaction categories in the append-only {@code ai_coin_transactions} ledger.
 */
public enum AiCoinTxType {
    SIGNUP_BONUS("Quà tặng đăng nhập lần đầu"),
    REWARD_ID_VERIFY("Thưởng xác minh tài khoản thành công"),
    DAILY_CHECKIN("Điểm danh hằng ngày"),
    AI_GENERATE("Tạo lịch trình bằng AI"),
    AI_REGENERATE("Làm lại lịch trình bằng AI"),
    AI_FIX_SUGGEST("AI gợi ý sửa & điểm thay thế"),
    AI_REFUND("Hoàn xu do lỗi dịch vụ AI"),
    REWARD_ITINERARY_RATE("Thưởng đánh giá lịch trình AI"),
    REWARD_PLACE_REVIEW("Thưởng review địa điểm thực tế"),
    REWARD_COMPANION_RATE("Thưởng đánh giá bạn đồng hành"),
    REWARD_SHARE_TRIP("Thưởng chia sẻ chuyến đi mẫu"),
    ADMIN_ADJUST("Điều chỉnh từ quản trị viên");

    private final String label;

    AiCoinTxType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
