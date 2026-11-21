package com.vietmate.advertising.service;

import com.vietmate.common.storage.FileRules;

import java.math.BigDecimal;
import java.util.Set;

/** Numbers and messages of the advertising rules BR-26 – BR-34 (R3 V.1, V.2 MSG106 – MSG116), agreed on 19/11/2026. */
public final class AdRules {

    private AdRules() {
    }

    /** BR-28. */
    public static final BigDecimal MIN_TOP_UP = BigDecimal.valueOf(200_000);
    /** BR-29. */
    public static final BigDecimal MIN_DAILY_BUDGET = BigDecimal.valueOf(20_000);
    public static final int MAX_BANNERS = 3;
    public static final int TITLE_MAX = 60;
    /** JPG / PNG / WEBP of at most 2 MB (BR-29). */
    public static final FileRules BANNER_IMAGE = new FileRules(Set.of("image/jpeg", "image/png", "image/webp"), 2L * 1024 * 1024);
    /** BR-30: active campaigns shown per position and province / city. */
    public static final int SLOTS = 5;
    /** BR-31. */
    public static final int TOKEN_MINUTES = 30;
    public static final int DUPLICATE_MINUTES = 30;
    public static final int CLICKS_PER_HOUR_PER_ADDRESS = 20;
    /** BR-32. */
    public static final int DISPUTE_DAYS = 7;
    /** JOB-10: MSG110 when the wallet covers fewer clicks than this. */
    public static final int LOW_BALANCE_CLICKS = 50;
    public static final int REASON_MAX = 500;
    /** BR-34: business licence photo or PDF of at most 5 MB, kept outside the web root. */
    public static final FileRules LICENCE = FileRules.IMAGE_OR_PDF_5MB;
    public static final String LICENCE_FOLDER = "private/partner-licences";
    /** BR-34: 10 digits, or 10 digits + "-" + 3 digits for a branch. */
    public static final String TAX_CODE_PATTERN = "^[0-9]{10}(-[0-9]{3})?$";

    public static final String MSG106 = "Số tiền nạp tối thiểu là 200.000 đ.";
    public static final String MSG107 = "Mã giao dịch ngân hàng này đã được dùng.";
    public static final String MSG108 = "Ngân sách ngày tối thiểu 20.000 đ và ngân sách tổng không được nhỏ hơn ngân sách ngày.";
    public static final String MSG109 = "Tài khoản đối tác của bạn đang bị khóa. Vui lòng liên hệ quản trị viên.";
    public static final String MSG111 = "Ví quảng cáo của bạn đã hết tiền. Các chiến dịch tạm ẩn cho đến khi bạn nạp thêm.";
    public static final String MSG112 = "Chỉ khiếu nại được phí click trong 7 ngày gần nhất.";
    public static final String MSG114 = "Mã số thuế không hợp lệ: gồm 10 chữ số, hoặc 10 chữ số, dấu gạch ngang và 3 chữ số với chi nhánh.";
    public static final String MSG115 = "Mã số thuế này đã được một đối tác khác đăng ký.";
    public static final String MSG116 = "Hồ sơ đối tác chưa được duyệt. Bạn chỉ nạp tiền và tạo chiến dịch được sau khi quản trị viên duyệt mã số thuế và giấy phép kinh doanh.";
    public static final String MSG113 = "Vui lòng xác minh danh tính trước khi đăng ký làm đối tác.";

    /** MSG110 with the number of clicks the wallet still covers. */
    public static String msg110(long clicks) {
        return "Ví quảng cáo của bạn chỉ còn đủ khoảng " + clicks + " lượt nhấp. Hãy nạp thêm để chiến dịch tiếp tục chạy.";
    }
}
