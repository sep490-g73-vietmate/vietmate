-- ============================================================================
-- VietMate Demo Seed: 8 Public Upcoming Trips (Recruiting Companions)
-- Clones real curated itinerary_days & activities from VietMate sample trips
-- (source trips owned by user 15 'lichtrinhmau@vietmate.vn') with future dates
-- in Jan–Feb 2027 so /discover, landing KPI, match scores, compare, favorites,
-- and join-request approval flows all have rich, realistic data for defense.
-- Safe to re-run (idempotent by owner_id + title).
-- ============================================================================
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS seed_demo_public_trip;
DELIMITER //

CREATE PROCEDURE seed_demo_public_trip(
    IN p_source_dest VARCHAR(150),
    IN p_owner_id BIGINT,
    IN p_title VARCHAR(150),
    IN p_description VARCHAR(1000),
    IN p_destination VARCHAR(150),
    IN p_start_date DATE,
    IN p_day_count TINYINT,
    IN p_night_count TINYINT,
    IN p_budget_min DECIMAL(12,0),
    IN p_budget_max DECIMAL(12,0),
    IN p_party_size TINYINT,
    IN p_interests VARCHAR(500),
    IN p_travel_style VARCHAR(20),
    IN p_min_age TINYINT,
    IN p_max_age TINYINT,
    IN p_criteria_interests VARCHAR(500),
    IN p_open_slots TINYINT,
    IN p_member_id_1 BIGINT,
    IN p_member_id_2 BIGINT
)
BEGIN
    DECLARE v_existing_id BIGINT DEFAULT NULL;
    DECLARE v_source_trip_id BIGINT DEFAULT NULL;
    DECLARE v_new_trip_id BIGINT DEFAULT NULL;
    DECLARE v_done INT DEFAULT 0;
    DECLARE v_src_day_id BIGINT;
    DECLARE v_day_num SMALLINT;
    DECLARE v_day_note VARCHAR(500);
    DECLARE v_day_dest VARCHAR(150);
    DECLARE v_new_day_id BIGINT;

    DECLARE cur_days CURSOR FOR
        SELECT id, day_number, note, destination
        FROM itinerary_days
        WHERE trip_id = v_source_trip_id
        ORDER BY day_number ASC;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;

    SELECT id INTO v_existing_id
    FROM trips
    WHERE owner_id = p_owner_id AND title = p_title
    LIMIT 1;
    SET v_done = 0;

    SELECT t.id INTO v_source_trip_id
    FROM trips t
    JOIN users u ON u.id = t.owner_id
    WHERE u.email = 'lichtrinhmau@vietmate.vn'
      AND t.destination = p_source_dest
    ORDER BY t.id ASC
    LIMIT 1;
    SET v_done = 0;

    IF v_existing_id IS NULL THEN
        INSERT INTO trips (
            owner_id, title, description, destination,
            start_date, end_date, day_count, night_count,
            budget_min, budget_max, budget, party_size,
            interests, travel_style, status, is_published, published_at,
            copied_from_trip_id
        ) VALUES (
            p_owner_id, p_title, p_description, p_destination,
            p_start_date, DATE_ADD(p_start_date, INTERVAL (p_day_count - 1) DAY),
            p_day_count, p_night_count,
            p_budget_min, p_budget_max, p_budget_max * p_party_size, p_party_size,
            p_interests, p_travel_style, 'UPCOMING', 1, NOW(),
            v_source_trip_id
        );
        SET v_new_trip_id = LAST_INSERT_ID();

        -- Owner + initial active members
        INSERT INTO trip_members (trip_id, user_id, role, status, joined_at)
        VALUES (v_new_trip_id, p_owner_id, 'OWNER', 'ACTIVE', NOW());

        IF p_member_id_1 IS NOT NULL AND p_member_id_1 <> p_owner_id THEN
            INSERT INTO trip_members (trip_id, user_id, role, status, joined_at)
            VALUES (v_new_trip_id, p_member_id_1, 'MEMBER', 'ACTIVE', NOW());
        END IF;

        IF p_member_id_2 IS NOT NULL AND p_member_id_2 <> p_owner_id AND p_member_id_2 <> p_member_id_1 THEN
            INSERT INTO trip_members (trip_id, user_id, role, status, joined_at)
            VALUES (v_new_trip_id, p_member_id_2, 'MEMBER', 'ACTIVE', NOW());
        END IF;

        -- Companion matching criteria
        INSERT INTO trip_criteria (
            trip_id, min_age, max_age, gender,
            min_budget, max_budget, interests, travel_style, open_slots
        ) VALUES (
            v_new_trip_id, p_min_age, p_max_age, 'ANY',
            p_budget_min, p_budget_max, p_criteria_interests, p_travel_style, p_open_slots
        );
    ELSE
        SET v_new_trip_id = v_existing_id;
    END IF;

    -- Clone days & activities from curated sample itinerary if trip currently has no days
    IF v_source_trip_id IS NOT NULL
       AND NOT EXISTS (SELECT 1 FROM itinerary_days WHERE trip_id = v_new_trip_id) THEN
        SET v_done = 0;
        OPEN cur_days;
        read_loop: LOOP
            FETCH cur_days INTO v_src_day_id, v_day_num, v_day_note, v_day_dest;
            IF v_done = 1 THEN
                LEAVE read_loop;
            END IF;

            INSERT INTO itinerary_days (trip_id, day_number, date, note, destination)
            VALUES (
                v_new_trip_id,
                v_day_num,
                DATE_ADD(p_start_date, INTERVAL (v_day_num - 1) DAY),
                v_day_note,
                COALESCE(v_day_dest, p_destination)
            );
            SET v_new_day_id = LAST_INSERT_ID();

            INSERT INTO activities (
                day_id, sequence, activity_type, place_id, place_name,
                address, latitude, longitude, start_time, end_time,
                estimated_cost, details, reason, locked
            )
            SELECT
                v_new_day_id, sequence, activity_type, place_id, place_name,
                address, latitude, longitude, start_time, end_time,
                estimated_cost, details, reason, 0
            FROM activities
            WHERE day_id = v_src_day_id
            ORDER BY sequence ASC;
        END LOOP;
        CLOSE cur_days;
    END IF;
END //

DELIMITER ;

-- 1. Đà Lạt (RELAXED, Owner: Lê Hải Đăng #11)
CALL seed_demo_public_trip(
    'Đà Lạt', 11,
    'Đà Lạt 3N2Đ: Săn mây, thác Datanla và cà phê sáng',
    'Nhóm nhẹ nhàng nghỉ dưỡng đầu năm tại Đà Lạt, ưu tiên chụp ảnh, quán cà phê view đồi thông và thưởng thức ẩm thực địa phương.',
    'Đà Lạt', '2027-01-08', 3, 2,
    2800000, 3800000, 5,
    'Cà phê, Chụp ảnh, Ẩm thực', 'RELAXED',
    20, 38, '["Cà phê","Chụp ảnh","Ẩm thực"]', 3,
    7, NULL
);

-- 2. Đà Nẵng – Hội An (BALANCED, Owner: Nguyễn Văn An #2 — có sẵn yêu cầu tham gia chờ duyệt)
CALL seed_demo_public_trip(
    'Đà Nẵng', 2,
    'Đà Nẵng – Hội An 4N3Đ: Biển Mỹ Khê, Bà Nà và phố cổ đèn lồng',
    'Kết hợp tắm biển Mỹ Khê, vui chơi Bà Nà Hills và dạo phố cổ Hội An buổi tối. Tuyển thêm bạn đồng hành vui vẻ, thích ăn hải sản và chụp ảnh.',
    'Đà Nẵng', '2027-01-15', 4, 3,
    4000000, 5500000, 6,
    'Biển, Ẩm thực, Chụp ảnh', 'BALANCED',
    20, 35, '["Biển","Ẩm thực","Chụp ảnh"]', 3,
    3, 5
);

-- 3. Ninh Bình cuối tuần (BALANCED, Owner: Bùi Xuân Bắc #14)
CALL seed_demo_public_trip(
    'Ninh Bình', 14,
    'Ninh Bình 2N1Đ cuối tuần: Tràng An, Tam Cốc và Hang Múa',
    'Chuyến đi ngắn cuối tuần từ Hà Nội, đi thuyền Tràng An, leo Hang Múa ngắm toàn cảnh Tam Cốc và thưởng thức đặc sản dê núi.',
    'Ninh Bình', '2027-01-16', 2, 1,
    1800000, 2600000, 4,
    'Chụp ảnh, Văn hóa, Ẩm thực', 'BALANCED',
    19, 35, '["Chụp ảnh","Văn hóa","Ẩm thực"]', 2,
    5, NULL
);

-- 4. Hà Giang (ADVENTUROUS, Owner: Giàng A Páo #12)
CALL seed_demo_public_trip(
    'Hà Giang', 12,
    'Hà Giang 4N3Đ: Chinh phục đèo Mã Pì Lèng và sông Nho Quế',
    'Cung đường Quản Bạ – Yên Minh – Đồng Văn – Mã Pì Lèng – sông Nho Quế cùng người bản địa dẫn đường, phù hợp bạn thích trải nghiệm và chụp ảnh phong cảnh.',
    'Hà Giang', '2027-01-22', 4, 3,
    3200000, 4500000, 6,
    'Leo núi, Cắm trại, Chụp ảnh', 'ADVENTUROUS',
    20, 38, '["Leo núi","Cắm trại","Chụp ảnh"]', 4,
    4, NULL
);

-- 5. Phú Quốc (BALANCED, Owner: Trần Thị Bình #3)
CALL seed_demo_public_trip(
    'Phú Quốc', 3,
    'Phú Quốc 4N3Đ: Bãi Sao, cáp treo Hòn Thơm và chợ đêm',
    'Khám phá đảo ngọc mùa nắng đẹp: tắm biển Bãi Sao, đi cáp treo Hòn Thơm, ngắm hoàng hôn Địa Trung Hải và thưởng thức hải sản chợ đêm.',
    'Phú Quốc', '2027-01-29', 4, 3,
    5000000, 6500000, 5,
    'Biển, Ẩm thực, Lặn biển', 'BALANCED',
    20, 38, '["Biển","Ẩm thực","Lặn biển"]', 3,
    6, NULL
);

-- 6. Sa Pa (ADVENTUROUS, Owner: Giàng A Páo #12)
CALL seed_demo_public_trip(
    'Sa Pa', 12,
    'Sa Pa 3N2Đ: Đỉnh Fansipan, bản Cát Cát và thung lũng Mường Hoa',
    'Chinh phục nóc nhà Đông Dương bằng cáp treo, trekking nhẹ qua bản Cát Cát – Lao Chải – Tả Van và thưởng thức lẩu cá hồi tối se lạnh.',
    'Sa Pa', '2027-02-05', 3, 2,
    3000000, 4200000, 5,
    'Leo núi, Chụp ảnh, Văn hóa', 'ADVENTUROUS',
    20, 40, '["Leo núi","Chụp ảnh","Văn hóa"]', 3,
    8, NULL
);

-- 7. Quy Nhơn (BALANCED, Owner: Lê Hải Đăng #11)
CALL seed_demo_public_trip(
    'Quy Nhơn', 11,
    'Quy Nhơn 3N2Đ: Kỳ Co, Eo Gió và khám phá tháp Chăm',
    'Lịch trình cân bằng giữa biển đảo Kỳ Co – Eo Gió, check-in tháp Đôi và trải nghiệm ẩm thực bánh xèo tôm nhảy, hải sản tươi sống.',
    'Quy Nhơn', '2027-02-12', 3, 2,
    3000000, 4200000, 5,
    'Biển, Ẩm thực, Chụp ảnh', 'BALANCED',
    20, 38, '["Biển","Ẩm thực","Chụp ảnh"]', 3,
    6, NULL
);

-- 8. Huế (RELAXED, Owner: Tôn Nữ Minh Thư #13)
CALL seed_demo_public_trip(
    'Huế', 13,
    'Huế 3N2Đ: Đại Nội, lăng tẩm, cà phê muối và sông Hương',
    'Chuyến đi chậm rãi cảm nhận nét cố đô: tham quan Đại Nội, lăng Khải Định – Minh Mạng, nghe ca Huế sông Hương và ghé các quán cà phê muối chuẩn vị.',
    'Huế', '2027-02-19', 3, 2,
    2800000, 3800000, 4,
    'Văn hóa, Cà phê, Lịch sử', 'RELAXED',
    20, 45, '["Văn hóa","Cà phê","Lịch sử"]', 2,
    7, NULL
);

DROP PROCEDURE IF EXISTS seed_demo_public_trip;

-- Seed 2 fresh PENDING join requests on Nguyễn Văn An's public Đà Nẵng – Hội An trip
-- so SCR-24 (Review Join Requests) is immediately demoable during final defense.
INSERT INTO join_requests (trip_id, user_id, message, match_score, status, type, created_at)
SELECT t.id, 7,
       'Chào An, mình thích chụp ảnh và ẩm thực miền Trung, lịch tháng 1 rất hợp nên xin tham gia cùng nhóm nhé!',
       84, 'PENDING', 'REQUEST', NOW()
FROM trips t
WHERE t.owner_id = 2
  AND t.title = 'Đà Nẵng – Hội An 4N3Đ: Biển Mỹ Khê, Bà Nà và phố cổ đèn lồng'
  AND NOT EXISTS (
      SELECT 1 FROM join_requests jr
      WHERE jr.trip_id = t.id AND jr.user_id = 7 AND jr.status = 'PENDING'
  )
LIMIT 1;

INSERT INTO join_requests (trip_id, user_id, message, match_score, status, type, created_at)
SELECT t.id, 8,
       'Mình đi làm ở Hà Nội, rất mong được đồng hành chuyến Đà Nẵng – Hội An với nhóm mình.',
       76, 'PENDING', 'REQUEST', NOW()
FROM trips t
WHERE t.owner_id = 2
  AND t.title = 'Đà Nẵng – Hội An 4N3Đ: Biển Mỹ Khê, Bà Nà và phố cổ đèn lồng'
  AND NOT EXISTS (
      SELECT 1 FROM join_requests jr
      WHERE jr.trip_id = t.id AND jr.user_id = 8 AND jr.status = 'PENDING'
  )
LIMIT 1;
