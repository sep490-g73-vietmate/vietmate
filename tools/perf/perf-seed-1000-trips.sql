-- NFR-PER-02 test data: 1,000 published UPCOMING trips for the search / filter measurement.
-- Run AFTER database/vietmate.sql, database/seed.sql and Demo/demo_setup.sql, on a TEST database only.
-- Every row has a title starting with 'PERF ' so perf-cleanup.sql removes exactly these rows.
USE vietmate;
SET @today = CURDATE();
SET SESSION cte_max_recursion_depth = 2000;

INSERT INTO trips (owner_id, title, description, destination, start_date, end_date, day_count, night_count,
                   budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published, published_at)
WITH RECURSIVE n (i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 1000)
SELECT 2 + (i MOD 7),                                                        -- owners: seed users 2 - 8
       CONCAT('PERF ', ELT(1 + (i MOD 8), 'Hà Giang', 'Đà Lạt', 'Đà Nẵng', 'Hội An', 'Phú Quốc', 'Hà Nội', 'Huế', 'Ninh Bình'), ' #', i),
       'Chuyến đi tạo cho kiểm thử hiệu năng tìm kiếm (NFR-PER-02).',
       ELT(1 + (i MOD 8), 'Hà Giang', 'Đà Lạt', 'Đà Nẵng', 'Hội An', 'Phú Quốc', 'Hà Nội', 'Huế', 'Ninh Bình'),
       @today + INTERVAL (5 + (i MOD 120)) DAY,
       @today + INTERVAL (5 + (i MOD 120) + 1 + (i MOD 4)) DAY,
       2 + (i MOD 4), 1 + (i MOD 4),
       1000000 + (i MOD 5) * 500000, 2000000 + (i MOD 5) * 500000, (2000000 + (i MOD 5) * 500000) * (2 + (i MOD 5)),
       2 + (i MOD 5),
       ELT(1 + (i MOD 4), '["Thiên nhiên","Ẩm thực"]', '["Biển"]', '["Văn hóa","Lịch sử"]', '["Chụp ảnh","Cà phê"]'),
       ELT(1 + (i MOD 3), 'RELAXED', 'BALANCED', 'ADVENTUROUS'),
       'UPCOMING', TRUE, NOW() - INTERVAL (i MOD 30) DAY
FROM n;

INSERT INTO trip_members (trip_id, user_id, role, status, joined_at)
SELECT id, owner_id, 'OWNER', 'ACTIVE', NOW() FROM trips WHERE title LIKE 'PERF %';

INSERT INTO trip_criteria (trip_id, gender, min_budget, max_budget, travel_style, open_slots)
SELECT id, 'ANY', budget_min, budget_max, travel_style, 1 + (id MOD 4) FROM trips WHERE title LIKE 'PERF %';

SELECT COUNT(*) AS published_upcoming_trips FROM trips WHERE is_published = TRUE AND status = 'UPCOMING';
