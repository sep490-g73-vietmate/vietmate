package com.vietmate.expense.service;

/**
 * Messages of the expense book (R3 V.2). The SRS gives MSG100 – MSG105 in English; the pages are Vietnamese, so they are
 * translated here with the same meaning.
 */
public final class ExpenseMessages {

    private ExpenseMessages() {
    }

    public static final String MSG04_AMOUNT = "Số tiền phải lớn hơn 0.";
    public static final String MSG05_SAVED = "Đã lưu thành công.";
    public static final String MSG06_DELETED = "Đã xóa thành công.";
    public static final String MSG07_NOT_ALLOWED = "Bạn không có quyền thực hiện thao tác này.";
    public static final String MSG92_HANDLED = "Mục này đã được xử lý. Danh sách đã được tải lại.";
    public static final String MSG101_LOCKED = "Khoản chi này không sửa được vì đã có khoản trả nợ được xác nhận sau đó.";
    public static final String MSG102_COMPLETED = "Chuyến đi đã kết thúc nên không thể thay đổi khoản chi.";
    public static final String MSG103_SETTLED = "Mọi khoản nợ đã được tất toán.";
    public static final String MSG105_CONFIRMED = "Đã xác nhận nhận tiền. Số dư đã được cập nhật.";
    public static final String MSG106_CLOSED_ROUND = "Khoản chi này thuộc đợt đã chốt sổ nên không sửa hoặc xóa được.";
    public static final String MSG107_NOTHING_TO_CLOSE = "Đợt hiện tại chưa có khoản chi nào để chốt sổ.";
    public static final String NOT_RECEIVED = "Đã báo người chuyển kiểm tra và chuyển lại.";

    /** MSG100 "The shares must add up to {amount}." */
    public static String msg100SharesTotal(long amount) {
        return "Tổng các phần chia phải bằng " + money(amount) + ".";
    }

    /** MSG104 "{creditor} has been told that you sent {amount}." */
    public static String msg104Sent(String creditor, long amount) {
        return "Đã báo " + creditor + " rằng bạn đã chuyển " + money(amount) + ".";
    }

    /** MSG108 "Round {n} has been closed: {count} expenses, {total}." */
    public static String msg108Closed(int roundNo, int count, long total) {
        return "Đã chốt sổ đợt " + roundNo + ": " + count + " khoản chi, tổng " + money(total) + ".";
    }

    public static String money(long value) {
        return String.format("%,d đ", value).replace(',', '.');
    }
}
