package com.vietmate.ai.dto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Suggested requests on the AI form (UC041): things a traveller seldom thinks of asking a general chatbot.
 * The form sends the codes; {@link #buildRequest} turns them into the request text that the AI and
 * {@code UserPromptConstraints} read, before the free text of the "Yêu cầu nâng cao" box.
 * Coded by Bắc (Weekly W12-6.10); each option is to be enforced by code in the AI module (Tùng).
 */
public enum AiRequestOption {

    ELDERLY_KIDS("Người đi cùng", "Có người lớn tuổi / trẻ nhỏ", "Tối đa 3 điểm mỗi ngày, ít leo dốc, có nghỉ trưa",
            "Đi cùng người già và trẻ nhỏ: lịch trình thư thả, tối đa 3 điểm mỗi ngày, ít leo dốc, có nghỉ trưa, không đi chơi khuya"),
    MOTION_SICK("Người đi cùng", "Có người hay say xe", "Gom điểm gần nhau, mỗi chặng tối đa 45 phút, tránh đèo",
            "Có người say xe: gom các điểm gần nhau, mỗi chặng di chuyển không quá 45 phút, tránh đường đèo"),
    NOON_REST("Người đi cùng", "Nghỉ trưa 12:30 – 14:00", "Chừa trống khung nghỉ trưa mỗi ngày",
            "Có giờ ngủ trưa khoảng 12h30 – 14h00"),
    DAY_LIMITS("Thời gian", "Ngày đầu tới muộn / ngày cuối về sớm", "Chọn giờ bắt đầu ngày đầu và giờ kết thúc ngày cuối",
            null),
    AVOID_NOON_SUN("Thời gian", "Tránh nắng gắt 11:00 – 15:00", "Điểm ngoài trời đi sáng sớm hoặc chiều muộn, giữa trưa vào trong nhà",
            "Tránh nắng gắt từ 11h đến 15h: điểm ngoài trời đi buổi sáng sớm hoặc chiều muộn, giữa trưa đi điểm trong nhà"),
    SUNRISE_SUNSET("Thời gian", "Ngắm bình minh hoặc hoàng hôn", "Thêm khung sáng sớm hoặc chiều muộn ở điểm ngắm cảnh",
            "Muốn ngắm bình minh hoặc hoàng hôn ở một điểm ngắm cảnh đẹp"),
    LATE_NIGHT("Thời gian", "Đi chơi khuya", "Tối chơi tới khoảng 23:30, có ăn khuya, sáng hôm sau đi muộn hơn",
            "Buổi tối muốn chơi khuya tới khoảng 23h30, có ăn khuya"),
    CHEAP_TICKETS("Chi phí", "Ưu tiên điểm miễn phí / vé rẻ", "Chọn trước các điểm không mất vé hoặc vé thấp",
            "Ưu tiên điểm tham quan miễn phí hoặc vé rẻ"),
    EXTRA_RESERVE("Chi phí", "Chừa nhiều tiền dự phòng", "Giữ lại khoảng 25 % ngân sách cho việc phát sinh",
            "Chừa nhiều tiền dự phòng (khoảng 25% ngân sách)"),
    VEGETARIAN("Ăn uống", "Ăn chay", "Bữa ăn ghi chay, gợi ý quán chay",
            "Ăn chay, ưu tiên quán chay"),
    RAIN_PLAN("Khác", "Kế hoạch dự phòng khi mưa", "Mỗi điểm ngoài trời có một điểm trong nhà gần đó để thay",
            "Có phương án dự phòng khi trời mưa: kèm điểm trong nhà gần các điểm ngoài trời"),
    CHECKOUT("Khác", "Ngày cuối trả phòng 12:00", "Nhắc trả phòng, gửi hành lý; điểm sau đó gần chỗ nghỉ",
            "Ngày cuối trả phòng lúc 12h, cần gửi hành lý, các điểm sau đó gần chỗ nghỉ"),
    DRESS_CODE("Khác", "Nhắc trang phục ở chùa, đền", "Ghi chú trang phục lịch sự ở điểm tâm linh",
            "Nhắc mặc trang phục lịch sự khi vào chùa, đền");

    /** Hours offered for the first-day start and the last-day end of {@link #DAY_LIMITS}. */
    public static final int MIN_HOUR = 6, MAX_HOUR = 22;

    private final String group;
    private final String label;
    private final String hint;
    private final String requestText;

    AiRequestOption(String group, String label, String hint, String requestText) {
        this.group = group;
        this.label = label;
        this.hint = hint;
        this.requestText = requestText;
    }

    public String getCode() {
        return name();
    }

    public String getGroup() {
        return group;
    }

    public String getLabel() {
        return label;
    }

    public String getHint() {
        return hint;
    }

    /** The options grouped for the form, in this order. */
    public static Map<String, List<AiRequestOption>> grouped() {
        Map<String, List<AiRequestOption>> map = new LinkedHashMap<>();
        for (AiRequestOption o : values()) {
            map.computeIfAbsent(o.group, k -> new ArrayList<>()).add(o);
        }
        return map;
    }

    /** Known codes only, without repeats, in enum order; unknown codes are ignored. */
    public static List<AiRequestOption> parse(List<String> codes) {
        List<AiRequestOption> out = new ArrayList<>();
        if (codes == null) {
            return out;
        }
        for (AiRequestOption o : values()) {
            if (codes.stream().anyMatch(c -> c != null && o.name().equalsIgnoreCase(c.trim()))) {
                out.add(o);
            }
        }
        return out;
    }

    /**
     * Request text for the AI: the chosen options, then the free text of the "Yêu cầu nâng cao" box.
     * {@code firstDayStart} / {@code lastDayEnd} are hours (6 – 22) used by {@link #DAY_LIMITS}.
     */
    public static String buildRequest(List<AiRequestOption> options, Integer firstDayStart, Integer lastDayEnd,
                                      String freeText) {
        List<String> parts = new ArrayList<>();
        for (AiRequestOption o : options) {
            if (o == DAY_LIMITS) {
                if (validHour(firstDayStart)) {
                    parts.add("Ngày đầu tôi muốn bắt đầu lúc " + firstDayStart + "h");
                }
                if (validHour(lastDayEnd)) {
                    parts.add("Ngày cuối kết thúc trước " + lastDayEnd + "h");
                }
            } else {
                parts.add(o.requestText);
            }
        }
        if (freeText != null && !freeText.isBlank()) {
            parts.add(freeText.trim());
        }
        return String.join(". ", parts);
    }

    private static boolean validHour(Integer h) {
        return h != null && h >= MIN_HOUR && h <= MAX_HOUR;
    }
}
