package com.vietmate.expense.service;

/**
 * Messages of the expense book (R3 V.2). The SRS gives MSG100 – MSG105 and MSG126 – MSG129 in English; the pages are Vietnamese, so they are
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
    public static final String MSG101_CLOSED = "Khoản chi này thuộc đợt đã chốt nên không thể thay đổi nữa.";
    public static final String MSG102_COMPLETED = "Chuyến đi đã kết thúc nên không thể thay đổi khoản chi.";
    public static final String MSG103_SETTLED = "Mọi khoản nợ đã được tất toán.";
    public static final String MSG105_CONFIRMED = "Đã xác nhận nhận tiền. Số dư đã được cập nhật.";
    public static final String MSG128_NOTHING_TO_CLOSE = "Không còn khoản chi nào đang mở để chốt.";
    public static final String MSG129_REPORTED = "Đã gửi báo cáo cho Chủ chuyến.";
    public static final String MSG02_REASON = "Vui lòng nhập lý do.";
    public static final String MSG03_REASON_LENGTH = "Lý do tối đa 255 ký tự.";
    public static final String NOT_RECEIVED = "Đã báo người chuyển kiểm tra và chuyển lại.";

    /** MSG100 "The shares must add up to {amount}." */
    public static String msg100SharesTotal(long amount) {
        return "Tổng các phần chia phải bằng " + money(amount) + ".";
    }

    /** MSG104 "{creditor} has been told that you sent {amount}." */
    public static String msg104Sent(String creditor, long amount) {
        return "Đã báo " + creditor + " rằng bạn đã chuyển " + money(amount) + ".";
    }

    /** MSG126 "Close round {n}? {count} expenses totaling {total} VND will be locked and can no longer be edited or deleted." */
    public static String msg126Confirm(int roundNo, int count, long total) {
        return "Chốt đợt " + roundNo + "? " + count + " khoản chi, tổng " + money(total)
                + " sẽ bị khóa và không sửa hoặc xóa được nữa.";
    }

    /** MSG127 "Round {n} has been closed. Payments are ready." */
    public static String msg127Closed(int roundNo) {
        return "Đã chốt đợt " + roundNo + ". Có thể bắt đầu thanh toán.";
    }

    public static String money(long value) {
        return String.format("%,d đ", value).replace(',', '.');
    }
}
