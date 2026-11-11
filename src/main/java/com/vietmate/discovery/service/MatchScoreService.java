package com.vietmate.discovery.service;

import com.vietmate.discovery.dto.MatchResult;
import com.vietmate.discovery.entity.MatchProfile;
import com.vietmate.discovery.entity.TripCriteriaView;

import java.time.LocalDate;

/**
 * % phù hợp giữa một Traveler và một chuyến công khai (GBR-21, R4 II.7.1).
 * Trọng số: ngân sách 30, phong cách 25, sở thích 20, độ tuổi 15, giới tính 10.
 * <ul>
 *   <li>Ngân sách: 100% trong khoảng của chủ chuyến, giảm tuyến tính về 0 khi lệch 50% ra ngoài khoảng.</li>
 *   <li>Phong cách: 100% nếu trùng, ngược lại 0.</li>
 *   <li>Sở thích: số sở thích chung ÷ số sở thích chủ chuyến yêu cầu.</li>
 *   <li>Độ tuổi: 100% nếu trong khoảng, ngược lại 0. Giới tính: 100% nếu đúng yêu cầu, ngược lại 0.</li>
 *   <li>Tiêu chí chủ chuyến không đặt bị bỏ khỏi mẫu số. % = Σ(trọng số × điểm) ÷ Σ(trọng số được dùng), làm tròn.</li>
 * </ul>
 * Ví dụ của GBR-21 ra 73%.
 */
public interface MatchScoreService {

    /**
     * @param profile  the traveler's match data; null when unknown
     * @param criteria the trip's companion criteria; null when the trip sets none
     * @return percent (null when nothing could be compared) and every criterion as matched, partly matched, missed or skipped
     */
    MatchResult score(MatchProfile profile, TripCriteriaView criteria, LocalDate today);
}
