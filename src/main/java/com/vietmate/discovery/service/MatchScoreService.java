package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * % phù hợp giữa một Traveler và một chuyến công khai (BR-21, R4 II.7.1).
 * Trọng số: ngân sách 30, phong cách 25, sở thích 20, độ tuổi 15, giới tính 10.
 * <ul>
 *   <li>Ngân sách: 100% trong khoảng mỗi người của chủ chuyến, giảm tuyến tính về 0 khi lệch 50% ra ngoài khoảng.
 *       Khoảng là khoảng ngân sách trong tiêu chí bạn đồng hành; chủ chuyến không đặt thì dùng khoảng ngân sách mỗi người
 *       của chuyến (UC027, DR-11 – W11-3.4).</li>
 *   <li>Phong cách: 100% nếu trùng, ngược lại 0.</li>
 *   <li>Sở thích: số sở thích chung ÷ số sở thích chủ chuyến yêu cầu.</li>
 *   <li>Độ tuổi: 100% nếu trong khoảng, ngược lại 0. Giới tính: 100% nếu đúng yêu cầu, ngược lại 0.</li>
 *   <li>Tiêu chí chủ chuyến không đặt bị bỏ khỏi mẫu số. % = Σ(trọng số × điểm) ÷ Σ(trọng số được dùng), làm tròn.</li>
 * </ul>
 * Ví dụ của BR-21 ra 73%.
 */
public interface MatchScoreService {

    /**
     * @param profile  the traveler's match data; null when unknown
     * @param criteria the trip's companion criteria; null when the trip sets none
     * @return percent (null when nothing could be compared) and every criterion as matched, partly matched, missed or skipped
     */
    default MatchResult score(MatchProfile profile, TripCriteriaView criteria, LocalDate today) {
        return score(profile, criteria, null, today);
    }

    /**
     * @param tripRange the trip's budget range of one person, used for the budget criterion when the criteria set no
     *                  budget; null when the trip has no budget
     */
    MatchResult score(MatchProfile profile, TripCriteriaView criteria, BudgetRange tripRange, LocalDate today);

    /**
     * Budget range of one person, VND; either bound may be null (open). {@link #of} keeps it null when both are.
     */
    record BudgetRange(BigDecimal min, BigDecimal max) {

        public static BudgetRange of(BigDecimal min, BigDecimal max) {
            return min == null && max == null ? null : new BudgetRange(min, max);
        }
    }
}
