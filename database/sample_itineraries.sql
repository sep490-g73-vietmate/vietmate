-- =====================================================================
-- VietMate – sample itineraries ("Lịch trình mẫu", tab "VietMate gợi ý" of /recommended-trips)
-- HOW TO USE: run after vietmate.sql, seed.sql and the two places_ticket_hours_*.sql files. It can be re-run at any
-- time and is safe on a server with real data: it only replaces the itineraries of the account vietmate.official.
-- Copies that users already made stay as they are.
--
-- 15 destinations, first drafted by the AI of the app, then edited by the team (real places of the places table, travel
-- times and opening hours checked by the feasibility check of the app: 100/100 on 19/12/2026).
-- Nobody can sign in with vietmate.official: its password hash is not a BCrypt hash.
-- =====================================================================
USE vietmate;
SET NAMES utf8mb4;
START TRANSACTION;

INSERT INTO users (email, username, full_name, password_hash, role, status, email_verified, is_verified)
SELECT 'lichtrinhmau@vietmate.vn', 'vietmate.official', 'VietMate', '!no-sign-in', 'TRAVELER', 'ACTIVE', TRUE, FALSE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username = 'vietmate.official');
SET @vm = (SELECT id FROM users WHERE username = 'vietmate.official');
DELETE FROM trips WHERE owner_id = @vm;   -- days, activities, members and the shared entry go with it

-- 1. Hà Nội
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Hà Nội 3 ngày 2 đêm: Văn Miếu, phố cổ và Hồ Gươm', 'Đi bộ quanh khu trung tâm, xen di tích với bảo tàng, buổi tối dạo phố cổ. Hợp với người đến Hà Nội lần đầu.', 'Hà Nội', 3, 2, NULL, 3000000, 6000000, 2, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Hà Nội 3 ngày 2 đêm: Văn Miếu, phố cổ và Hồ Gươm', 'Đi bộ quanh khu trung tâm, xen di tích với bảo tàng, buổi tối dạo phố cổ. Hợp với người đến Hà Nội lần đầu.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-1', 'Văn Miếu - Quốc Tử Giám', '58 Quốc Tử Giám, Quận Đống Đa, Thành phố Hà Nội', 21.0281000, 105.8355000, '08:00', '09:45', 140000, NULL, 'Trường đại học đầu tiên của Việt Nam, nên đi sớm cho vắng.'),
  (@d, 2, 'PLACE', 'VNT-CURATED-45A58726', 'Hoàng thành Thăng Long', '19C Hoàng Diệu, Quận Ba Đình, Thành phố Hà Nội', 21.0341000, 105.8401000, '10:00', '11:45', 200000, NULL, 'Di sản thế giới, xem nền cung điện và Cột cờ Hà Nội.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0341000, 105.8401000, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-342', 'Quảng trường Ba Đình', 'Đường Hùng Vương, Quận Ba Đình, Thành phố Hà Nội', 21.0368000, 105.8346000, '13:20', '14:20', 0, NULL, 'Quảng trường rộng trước Lăng Chủ tịch Hồ Chí Minh.'),
  (@d, 5, 'PLACE', 'VNT-DEST-54', 'Chùa Một Cột', 'Phố Chùa Một Cột, Quận Ba Đình, Thành phố Hà Nội', 21.0359000, 105.8336000, '14:25', '15:15', 0, NULL, 'Ngôi chùa nhỏ trên một cột đá giữa hồ, ngay cạnh quảng trường.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0359000, 105.8336000, '18:30', '19:30', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-DEST-31', 'Khu phố cổ Hà Nội', 'Thành phố Hà Nội', 21.0341000, 105.8508000, '19:45', '20:45', 0, NULL, 'Dạo 36 phố phường, ăn vặt buổi tối.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0341000, 105.8508000, '21:00', '22:00', 1040000, '420.000 – 620.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0307000, 105.8524000, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-26', 'Đền Ngọc Sơn', 'Quận Hoàn Kiếm, Thành phố Hà Nội', 21.0307000, 105.8524000, '08:45', '10:00', 100000, NULL, 'Qua cầu Thê Húc vào đền giữa Hồ Gươm.'),
  (@d, 3, 'PLACE', 'VNT-DEST-568', 'Điểm du lịch Di tích Lịch sử nhà tù Hỏa Lò', 'Số 1 phố Hỏa Lò, Cửa Nam, Quận Hoàn Kiếm, Thành phố Hà Nội', 21.0253000, 105.8465000, '10:20', '11:45', 100000, NULL, 'Di tích nhà tù thời Pháp, có thuyết minh.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0253000, 105.8465000, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-557', 'Bảo tàng Phụ nữ Việt Nam', 'Số 36 Lý Thường Kiệt, Quận Hoàn Kiếm, Thành phố Hà Nội', 21.0235000, 105.8517000, '13:20', '14:50', 80000, NULL, 'Trưng bày áo dài, tín ngưỡng và đời sống phụ nữ.'),
  (@d, 6, 'PLACE', 'VNT-DEST-570', 'Điểm du lịch Bảo tàng Lịch sử quốc gia', 'Số 1 Phạm Ngũ Lão và 25 Tôn Đản, Quận Hoàn Kiếm, Thành phố Hà Nội', 21.0247000, 105.8595000, '15:10', '16:40', 80000, NULL, 'Hiện vật từ thời tiền sử đến nhà Nguyễn.'),
  (@d, 7, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0247000, 105.8595000, '18:30', '19:30', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 8, 'PLACE', 'VNT-DEST-53', 'Hồ Hoàn Kiếm', 'Hồ Hoàn Kiếm còn được gọi là Hồ Gươm là một hồ nước ngọt tự nhiên, Hoàn Kiếm, Quận Hoàn Kiếm, Thành phố Hà Nội', 21.0288000, 105.8522000, '19:45', '20:45', 0, NULL, 'Hóng mát quanh hồ buổi tối.'),
  (@d, 9, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0288000, 105.8522000, '21:00', '22:00', 1040000, '420.000 – 620.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0403000, 105.7987000, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-384', 'Bảo tàng Dân tộc học Việt Nam', 'Đường Nguyễn Văn Huyên, Quận Cầu Giấy, Thành phố Hà Nội', 21.0403000, 105.7987000, '09:10', '11:20', 80000, NULL, 'Nhà sàn, nhà rông thật ngoài trời, trẻ em rất thích.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Nội (vị trí ước tính trước khi chọn)', 21.0403000, 105.7987000, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-556', 'Bảo tàng Mỹ thuật Việt Nam', 'Số 66 phố Nguyễn Thái Học, Quận Ba Đình, Thành phố Hà Nội', 21.0305000, 105.8371000, '13:40', '15:10', 80000, NULL, 'Tranh sơn mài, điêu khắc cổ.'),
  (@d, 5, 'PLACE', 'VNT-DEST-240', 'Chùa Trấn Quốc', 'Đường Thanh Niên, Quận Tây Hồ, Thành phố Hà Nội', 21.0478000, 105.8368000, '15:30', '16:45', 0, NULL, 'Ngôi chùa cổ bên Hồ Tây.');

-- 2. Ninh Bình
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Ninh Bình 2 ngày 1 đêm: Tràng An, Tam Cốc và Hang Múa', 'Cuối tuần gần Hà Nội, ngày đầu Tam Cốc và Hang Múa, ngày sau dành trọn cho Tràng An.', 'Ninh Bình', 2, 1, NULL, 2000000, 8000000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Ninh Bình 2 ngày 1 đêm: Tràng An, Tam Cốc và Hang Múa', 'Cuối tuần gần Hà Nội, ngày đầu Tam Cốc và Hang Múa, ngày sau dành trọn cho Tràng An.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-95', 'Tam Cốc - Bích Động', 'Thôn Ðam Khê, Huyện Hoa Lư, Ninh Bình', 20.2160000, 105.9470000, '08:00', '10:15', 1000000, NULL, 'Đi thuyền qua ba hang giữa cánh đồng lúa.'),
  (@d, 2, 'PLACE', 'VNT-CURATED-EDB83826', 'Làng mộc Phúc Lộc', 'Đường Lê Duẩn, Phường Nam Hoa Lư, Tỉnh Ninh Bình', 20.2334600, 105.9813600, '10:45', '11:45', 0, NULL, 'Làng mộc có nghề lâu đời.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Ninh Bình (vị trí ước tính trước khi chọn)', 20.2334600, 105.9813600, '12:00', '13:00', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-B5A43EFB', 'Hang Múa', 'Thôn Khê Đầu Hạ, Xã Ninh Xuân, Huyện Hoa Lư, Ninh Bình', 20.2261000, 105.9261000, '13:30', '15:45', 600000, NULL, 'Leo gần 500 bậc đá ngắm toàn cảnh Tam Cốc.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-C6D161E2', 'Động Am Tiên (Tuyệt Tịnh Cốc)', 'Xã Trường Yên, Huyện Hoa Lư, Ninh Bình', 20.2750000, 105.9140000, '16:30', '17:45', 400000, NULL, 'Thung lũng và hồ nước giữa núi đá.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Ninh Bình (vị trí ước tính trước khi chọn)', 20.2750000, 105.9140000, '18:30', '19:30', 520000, '100.000 – 160.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-255D67C5', 'Phố cổ Hoa Lư', 'Khu vực núi Kỳ Lân, Phường Tân Thành, Thành phố Ninh Bình, Ninh Bình', 20.2580000, 105.9720000, '19:50', '20:50', 0, NULL, 'Dạo phố cổ lên đèn lồng.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Ninh Bình (vị trí ước tính trước khi chọn)', 20.2580000, 105.9720000, '21:00', '22:00', 2040000, '410.000 – 610.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Ninh Bình (vị trí ước tính trước khi chọn)', 20.2526850, 105.9180770, '07:30', '08:30', 240000, '50.000 – 70.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-236', 'Khu du lịch sinh thái Tràng An', 'Ninh Bình', 20.2526850, 105.9180770, '08:50', '16:00', 1200000, NULL, 'Đi thuyền thăm hang và đền, ăn trưa trong khu.');

-- 3. Hà Giang
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Hà Giang 4 ngày 3 đêm: cao nguyên đá và sông Nho Quế', 'Cung đường Quản Bạ – Đồng Văn – Mã Pì Lèng. Đường đèo dài, mỗi ngày nên xuất phát đúng giờ.', 'Hà Giang', 4, 3, NULL, 4000000, 16000000, 4, NULL, 'ADVENTUROUS', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Hà Giang 4 ngày 3 đêm: cao nguyên đá và sông Nho Quế', 'Cung đường Quản Bạ – Đồng Văn – Mã Pì Lèng. Đường đèo dài, mỗi ngày nên xuất phát đúng giờ.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-F433DCBA', 'Cột mốc số 0 Hà Giang', 'Đường Nguyễn Trãi, Phường Nguyễn Trãi, Thành phố Hà Giang, Hà Giang', 22.8233000, 104.9839000, '08:00', '08:45', 0, NULL, 'Chụp ảnh ở điểm bắt đầu hành trình.'),
  (@d, 2, 'PLACE', 'VNT-CURATED-0F871CFF', 'Bảo tàng tỉnh Hà Giang', '148 Trần Hưng Đạo, Thành phố Hà Giang, Hà Giang', 22.8307500, 104.9836340, '09:00', '10:30', 120000, NULL, 'Tìm hiểu các dân tộc vùng cao trước khi lên đèo.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 22.8307500, 104.9836340, '12:00', '13:00', 600000, '120.000 – 180.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'seed-place-quan-ba', 'Cổng trời Quản Bạ', 'Quản Bạ, Hà Giang', 23.0492816, 104.9926772, '14:30', '15:20', 0, NULL, 'Điểm dừng ngắm toàn thung lũng Quản Bạ.'),
  (@d, 5, 'PLACE', 'VNT-DEST-518', 'Núi đôi Quản Bạ', 'Huyện Quản Bạ, Hà Giang', 23.0640385, 105.0015817, '15:40', '16:40', 0, NULL, 'Cặp núi đôi nổi tiếng giữa cánh đồng.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.0640385, 105.0015817, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.0640385, 105.0015817, '21:00', '22:00', 2080000, '420.000 – 620.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.0489449, 105.0431069, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-1532E6BE', 'Hợp tác xã Lanh Lùng Tám', 'Xã Lùng Tám, Huyện Quản Bạ, Hà Giang', 23.0489449, 105.0431069, '08:55', '09:55', 0, NULL, 'Xem người Mông dệt và nhuộm vải lanh.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-76632BB1', 'Dốc Thẩm Mã', 'Quốc lộ 4C, Xã Lũng Thầu, Huyện Đồng Văn, Hà Giang', 23.1693868, 105.1946859, '11:20', '11:50', 0, NULL, 'Khúc cua uốn lượn, dừng chụp ảnh ngắn.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.1693868, 105.1946859, '12:00', '13:00', 600000, '120.000 – 180.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-184', 'Dinh thự họ Vương', 'Huyện Đồng Văn, Hà Giang', 23.2562848, 105.2621257, '13:40', '15:00', 120000, NULL, 'Dinh thự trăm năm của vua Mèo.'),
  (@d, 6, 'PLACE', 'VNT-DEST-459', 'Cột cờ Lũng Cú', 'Lũng Cú, Huyện Đồng Văn, Hà Giang', 23.3634061, 105.3163001, '16:00', '17:25', 160000, NULL, 'Cột cờ ở điểm cực Bắc.'),
  (@d, 7, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.3634061, 105.3163001, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 8, 'PLACE', 'VNT-CURATED-105C05BE', 'Phố cổ Đồng Văn', 'Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang', 23.2782612, 105.3613780, '19:55', '20:50', 0, NULL, 'Nhà trình tường, quán cà phê đèn lồng.'),
  (@d, 9, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.2782612, 105.3613780, '21:00', '22:00', 2080000, '420.000 – 620.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.2802448, 105.3616472, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-8C27901B', 'Pháo đài Đồn Cao', 'Đồi phía trên Thị trấn Đồng Văn, Huyện Đồng Văn, Hà Giang', 23.2802448, 105.3616472, '08:45', '10:00', 0, NULL, 'Đi bộ lên ngắm toàn thị trấn Đồng Văn.'),
  (@d, 3, 'PLACE', 'VNT-DEST-594', 'Đèo Mã Pì Lèng', 'Huyện Đồng Văn, Hà Giang', 23.2408602, 105.4123006, '10:45', '11:40', 0, NULL, 'Một trong những con đèo đẹp nhất Việt Nam.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.2408602, 105.4123006, '12:00', '13:00', 600000, '120.000 – 180.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-D6B560A0', 'Sông Nho Quế – Hẻm vực Tu Sản', 'Xã Pả Vi, Huyện Mèo Vạc, Hà Giang', 23.2227635, 105.4421632, '13:50', '16:30', 480000, NULL, 'Đi thuyền qua hẻm vực sâu nhất Đông Nam Á.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.2227635, 105.4421632, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.2227635, 105.4421632, '21:00', '22:00', 2080000, '420.000 – 620.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 4);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.0739791, 105.0147711, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hà Giang (vị trí ước tính trước khi chọn)', 23.0739791, 105.0147711, '12:00', '13:00', 600000, '120.000 – 180.000 đ / người', NULL),
  (@d, 3, 'PLACE', 'VNT-CURATED-26C59EC9', 'Hang Lùng Khúy', 'Thôn Lùng Khúy, Xã Quản Bạ, Huyện Quản Bạ, Hà Giang', 23.0739791, 105.0147711, '14:45', '16:30', 200000, NULL, 'Hang động lớn trên đường quay về Hà Giang.');

-- 4. Sa Pa
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Sa Pa 3 ngày 2 đêm: Fansipan, Cát Cát và Mường Hoa', 'Một ngày dành trọn cho đỉnh Fansipan, còn lại đi bản làng và ruộng bậc thang. Mang áo ấm và giày đế chống trượt.', 'Sa Pa', 3, 2, NULL, 3500000, 7000000, 2, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Sa Pa 3 ngày 2 đêm: Fansipan, Cát Cát và Mường Hoa', 'Một ngày dành trọn cho đỉnh Fansipan, còn lại đi bản làng và ruộng bậc thang. Mang áo ấm và giày đế chống trượt.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-55898D2D', 'Nhà thờ đá Sa Pa', 'Quảng trường trung tâm, Thị xã Sa Pa, Lào Cai', 22.3350884, 103.8423651, '08:00', '08:50', 0, NULL, 'Nhà thờ đá ngay trung tâm thị xã.'),
  (@d, 2, 'PLACE', 'VNT-DEST-167', 'Núi Hàm Rồng', 'Thị xã Sa Pa', 22.3345740, 103.8477709, '09:10', '11:30', 140000, NULL, 'Leo nhẹ, ngắm toàn cảnh Sa Pa.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3345740, 103.8477709, '12:00', '13:00', 340000, '140.000 – 200.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-249', 'Làng Cát Cát ở Sa Pa', 'Thị xã Sa Pa', 22.3310248, 103.8339731, '13:30', '16:30', 0, NULL, 'Bản của người Mông, có thác và nhà máy thủy điện cũ.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3310248, 103.8339731, '18:30', '19:30', 440000, '180.000 – 260.000 đ / người', NULL),
  (@d, 6, 'PLACE', 'VNT-CURATED-FA149C9E', 'Chợ Sa Pa', 'Đường Lương Định Của, Thị xã Sa Pa, Lào Cai', 22.3385359, 103.8515354, '19:45', '20:45', 0, NULL, 'Dạo chợ tối, mua thổ cẩm và đồ nướng.'),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3385359, 103.8515354, '21:00', '22:00', 1320000, '530.000 – 790.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3369375, 103.8241875, '07:30', '08:30', 200000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-3A1D98E5', 'Cáp treo Fansipan (Sun World Fansipan Legend)', 'Đường Nguyễn Chí Thanh, Thị xã Sa Pa, Lào Cai', 22.3369375, 103.8241875, '08:45', '14:15', 1700000, NULL, 'Đi cáp treo lên nóc nhà Đông Dương, ăn trưa trong khu.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-F414352D', 'Thác Bạc Sa Pa', 'Quốc lộ 4D, Thị xã Sa Pa, Lào Cai', 22.3618874, 103.7777230, '15:10', '16:00', 40000, NULL, 'Thác cao đổ thẳng bên đường đèo.'),
  (@d, 4, 'PLACE', 'VNT-CURATED-D46713DB', 'Đỉnh đèo Ô Quy Hồ', 'Quốc lộ 4D, đèo Ô Quy Hồ (giáp Lai Châu)', 22.3527515, 103.7653048, '16:20', '17:15', 0, NULL, 'Ngắm hoàng hôn trên đèo.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3527515, 103.7653048, '18:30', '19:30', 440000, '180.000 – 260.000 đ / người', NULL),
  (@d, 6, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3527515, 103.7653048, '21:00', '22:00', 1320000, '530.000 – 790.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3105017, 103.8758580, '07:30', '08:30', 200000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-2A13FB03', 'Bản Lao Chải', 'Lao Chải, Thị xã Sa Pa, Lào Cai', 22.3105017, 103.8758580, '08:55', '10:20', 140000, NULL, 'Đi bộ giữa ruộng bậc thang.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-4BDE671A', 'Bản Tả Van', 'Xã Tả Van, Thị xã Sa Pa, Lào Cai', 22.3026802, 103.8888055, '10:40', '11:40', 0, NULL, 'Bản của người Giáy, nhiều homestay yên tĩnh.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Sa Pa (vị trí ước tính trước khi chọn)', 22.3026802, 103.8888055, '12:00', '13:00', 340000, '140.000 – 200.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-7C831E8F', 'Thung lũng Mường Hoa', 'Lao Chải – Tả Van, Thị xã Sa Pa, Lào Cai', 22.3141830, 103.8765109, '13:30', '15:00', 0, NULL, 'Thung lũng ruộng bậc thang rộng nhất Sa Pa.'),
  (@d, 6, 'PLACE', 'VNT-CURATED-26881F43', 'Bãi đá cổ Sa Pa', 'Thung lũng Mường Hoa, Xã Tả Van, Thị xã Sa Pa', 22.3041235, 103.8986400, '15:20', '16:30', 0, NULL, 'Những tảng đá khắc hình cổ.');

-- 5. Hạ Long
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Hạ Long 2 ngày 1 đêm: du thuyền ngắm vịnh và Bãi Cháy', 'Nhịp chậm, buổi sáng đi tàu thăm vịnh, chiều tắm biển. Vé tàu mua riêng theo tuyến, nên đặt trước.', 'Hạ Long', 2, 1, NULL, 2800000, 11200000, 4, NULL, 'RELAXED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Hạ Long 2 ngày 1 đêm: du thuyền ngắm vịnh và Bãi Cháy', 'Nhịp chậm, buổi sáng đi tàu thăm vịnh, chiều tắm biển. Vé tàu mua riêng theo tuyến, nên đặt trước.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-48BAE540', 'Vịnh Hạ Long', 'Thành phố Hạ Long, Quảng Ninh', 20.9100512, 107.1839024, '08:30', '11:30', 0, NULL, 'Đi tàu thăm vịnh, di sản thiên nhiên thế giới.'),
  (@d, 2, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hạ Long (vị trí ước tính trước khi chọn)', 20.9100512, 107.1839024, '12:00', '13:00', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 3, 'PLACE', 'VNT-CURATED-645D5C1C', 'Bãi tắm Bãi Cháy', 'Đường Hạ Long, Bãi Cháy, Quảng Ninh', 20.9470142, 107.0496094, '14:00', '16:45', 0, NULL, 'Bãi tắm cát trắng ngay trung tâm.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hạ Long (vị trí ước tính trước khi chọn)', 20.9470142, 107.0496094, '18:30', '19:30', 1120000, '220.000 – 340.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-2C5170B6', 'Chợ đêm Hạ Long (Quảng trường Sun Carnival)', '9 Đường Hạ Long, Bãi Cháy, Quảng Ninh', 20.9504176, 107.0429808, '19:45', '20:45', 0, NULL, 'Ăn vặt và mua quà buổi tối.'),
  (@d, 6, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hạ Long (vị trí ước tính trước khi chọn)', 20.9504176, 107.0429808, '21:00', '22:00', 4480000, '900.000 – 1.340.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hạ Long (vị trí ước tính trước khi chọn)', 20.9487077, 107.0975080, '07:30', '08:30', 520000, '100.000 – 160.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-1115', 'Bảo tàng - Thư viện tỉnh - Quảng trường 30/10', 'phường Hồng Hải, thành phố Hạ Long, Hạ Long, Thành phố Hạ Long, Quảng Ninh', 20.9487077, 107.0975080, '08:50', '10:20', 0, NULL, 'Tòa nhà ốp kính đen, trưng bày về biển và vùng mỏ.'),
  (@d, 3, 'PLACE', 'VNT-DEST-1112', 'Chùa Long Tiên', 'Phường Bạch Đằng, thành phố Hạ Long, Thành phố Hạ Long, Quảng Ninh', 20.9495950, 107.0801685, '10:35', '11:35', 0, NULL, 'Ngôi chùa dưới chân núi Bài Thơ.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hạ Long (vị trí ước tính trước khi chọn)', 20.9495950, 107.0801685, '12:00', '13:00', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-63A214FA', 'Công viên Sun World Hạ Long', '9 Đường Hạ Long, Bãi Cháy, Quảng Ninh', 20.9555880, 107.0493252, '13:40', '16:45', 0, NULL, 'Công viên giải trí và vòng quay ngắm vịnh.');

-- 6. Hải Phòng
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Hải Phòng – Cát Bà 3 ngày 2 đêm: phố cảng và đảo xanh', 'Ngày đầu ở nội thành, hai ngày sau ra đảo Cát Bà. Nhớ xem trước giờ phà hoặc cáp treo ra đảo.', 'Hải Phòng', 3, 2, NULL, 3000000, 12000000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Hải Phòng – Cát Bà 3 ngày 2 đêm: phố cảng và đảo xanh', 'Ngày đầu ở nội thành, hai ngày sau ra đảo Cát Bà. Nhớ xem trước giờ phà hoặc cáp treo ra đảo.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-5DC86B1A', 'Nhà hát Thành phố Hải Phòng', '28 Trần Hưng Đạo, Hồng Bàng, Hải Phòng', 20.8573109, 106.6818150, '08:00', '08:50', 0, NULL, 'Nhà hát kiểu Pháp ở trung tâm.'),
  (@d, 2, 'PLACE', 'VNT-DEST-305', 'Đền Nghè', 'Quận Lê Chân, Thành phố Hải Phòng', 20.8546274, 106.6802915, '09:05', '10:00', 0, NULL, 'Đền thờ nữ tướng Lê Chân.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-84DE1408', 'Bảo tàng Hải Phòng', '66 Điện Biên Phủ, Hồng Bàng, Hải Phòng', 20.8618161, 106.6827041, '10:20', '11:40', 0, NULL, 'Tìm hiểu lịch sử thành phố cảng.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.8618161, 106.6827041, '12:00', '13:00', 640000, '130.000 – 190.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-611', 'Chùa Phổ Chiếu', 'Xóm Miếu 2, Quận Lê Chân, Thành phố Hải Phòng', 20.8424098, 106.6775562, '13:30', '14:45', 0, NULL, 'Ngôi chùa cổ yên tĩnh trong phố.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.8424098, 106.6775562, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-012DDEC6', 'Phố đi bộ Hải Phòng', 'Phố Tam Bạc, Hồng Bàng, Hải Phòng', 20.8558749, 106.6703340, '19:45', '20:45', 0, NULL, 'Dạo phố, nghe nhạc, ăn bánh mì cay.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.8558749, 106.6703340, '21:00', '22:00', 2400000, '480.000 – 720.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7887703, 106.9974369, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7887703, 106.9974369, '12:00', '13:00', 640000, '130.000 – 190.000 đ / người', NULL),
  (@d, 3, 'PLACE', 'VNT-CURATED-479C855C', 'Động Trung Trang', 'Đường xuyên đảo Cát Bà, Xã Trân Châu, Huyện Cát Hải, Thành phố Hải Phòng', 20.7887703, 106.9974369, '13:40', '15:10', 0, NULL, 'Hang động trong vườn quốc gia Cát Bà.'),
  (@d, 4, 'PLACE', 'VNT-CURATED-9EF020E2', 'Bãi tắm Cát Cò 1', 'Thị trấn Cát Bà, Cát Hải, Hải Phòng', 20.7177766, 107.0527438, '16:00', '17:40', 0, NULL, 'Tắm biển ở bãi đẹp nhất đảo.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7177766, 107.0527438, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 6, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7177766, 107.0527438, '21:00', '22:00', 2400000, '480.000 – 720.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7237207, 107.0465615, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-638', 'Vịnh Lan Hạ', 'Huyện Cát Hải, Thành phố Hải Phòng', 20.7237207, 107.0465615, '08:45', '11:30', 0, NULL, 'Đi thuyền, chèo kayak ngắm vịnh.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Hải Phòng (vị trí ước tính trước khi chọn)', 20.7237207, 107.0465615, '12:00', '13:00', 640000, '130.000 – 190.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-D0652D4F', 'Pháo đài Thần Công (Cao điểm 177)', 'Thị trấn Cát Bà, Huyện Cát Hải, Thành phố Hải Phòng', 20.7232543, 107.0544648, '13:30', '15:00', 0, NULL, 'Ngắm toàn cảnh thị trấn và biển từ trên cao.');

-- 7. Huế
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Huế 3 ngày 2 đêm: Đại Nội, lăng tẩm và sông Hương', 'Nhịp thong thả, mỗi ngày không quá bốn điểm. Hợp với người lớn tuổi và gia đình.', 'Huế', 3, 2, NULL, 3000000, 6000000, 2, NULL, 'RELAXED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Huế 3 ngày 2 đêm: Đại Nội, lăng tẩm và sông Hương', 'Nhịp thong thả, mỗi ngày không quá bốn điểm. Hợp với người lớn tuổi và gia đình.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-84', 'Kinh thành Huế', 'Thành phố Huế, Thành phố Huế', 16.4769400, 107.5739587, '08:00', '10:45', 400000, NULL, 'Đi trọn Đại Nội, nên đến sớm cho mát.'),
  (@d, 2, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4769400, 107.5739587, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 3, 'PLACE', 'VNT-DEST-243', 'Bảo tàng Mỹ thuật Cung đình Huế', 'Số 3 đường Lê Trực, Thành phố Huế, Thành phố Huế', 16.4713100, 107.5819400, '13:30', '14:45', 100000, NULL, 'Đồ dùng của vua và hoàng tộc.'),
  (@d, 4, 'PLACE', 'VNT-DEST-223', 'Chùa Thiên Mụ', 'Thành phố Huế, Thành phố Huế', 16.4536000, 107.5448000, '15:15', '16:30', 0, NULL, 'Tháp Phước Duyên bên bờ sông Hương.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4536000, 107.5448000, '18:30', '19:30', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 6, 'PLACE', 'VNT-CURATED-5E445F59', 'Phố đi bộ Huế (Phạm Ngũ Lão – Chu Văn An – Võ Thị Sáu)', 'Phường Phú Hội, Thành phố Huế, Tỉnh Thừa Thiên Huế', 16.4681333, 107.5947243, '19:45', '20:45', 0, NULL, 'Phố đi bộ cuối tuần, từ thứ Sáu đến Chủ nhật.'),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4681333, 107.5947243, '21:00', '22:00', 1060000, '420.000 – 640.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.3989535, 107.5902955, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-62', 'Lăng Khải Định (Ứng Lăng)', 'Thị xã Hương Thủy, Thành phố Huế', 16.3989535, 107.5902955, '08:55', '10:15', 300000, NULL, 'Lăng ghép sành sứ rất cầu kỳ.'),
  (@d, 3, 'PLACE', 'VNT-DEST-124', 'Lăng Minh Mạng', 'Thị xã Hương Trà, Thành phố Huế', 16.3875386, 107.5702467, '10:40', '11:40', 300000, NULL, 'Lăng giữa rừng và hồ nước.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.3875386, 107.5702467, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-1284', 'Làng Hương Thủy Xuân', '84 Huyền Trân Công Chúa, Thủy Xuân, Thành phố Huế', 16.4355016, 107.5622345, '13:45', '14:45', 0, NULL, 'Chụp ảnh với những bó hương nhiều màu.'),
  (@d, 6, 'PLACE', 'VNT-DEST-1285', 'Đồi Vọng Cảnh', '102 Huyền Trân Công Chúa, Thủy Xuân, Thành phố Huế', 16.4272170, 107.5649390, '15:00', '16:40', 0, NULL, 'Ngắm sông Hương từ trên đồi.'),
  (@d, 7, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4272170, 107.5649390, '18:30', '19:30', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4272170, 107.5649390, '21:00', '22:00', 1060000, '420.000 – 640.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4566559, 107.5982816, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-299', 'Cung An Định', 'Số 97 đường Phan Đình Phùng, Thành phố Huế, Thành phố Huế', 16.4566559, 107.5982816, '08:45', '10:00', 100000, NULL, 'Cung điện kiểu châu Âu của vua Khải Định.'),
  (@d, 3, 'PLACE', 'VNT-DEST-28', 'Chợ Đông Ba', 'Thành phố Huế, Thành phố Huế', 16.4726220, 107.5885010, '10:20', '11:30', 0, NULL, 'Mua mè xửng, nón lá, ăn bánh lọc.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Huế (vị trí ước tính trước khi chọn)', 16.4726220, 107.5885010, '12:00', '13:00', 280000, '110.000 – 170.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-316', 'Nhà vườn An Hiển', 'Làng Xuân Hoà, Thành phố Huế, Thành phố Huế', 16.4553122, 107.5537736, '13:30', '15:00', 100000, NULL, 'Nhà rường và khu vườn truyền thống.');

-- 8. Đà Nẵng
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Đà Nẵng – Hội An 4 ngày 3 đêm: biển, Bà Nà và phố cổ', 'Một ngày ở Bà Nà, một ngày ở Hội An, còn lại ở biển Mỹ Khê. Hợp với nhóm bạn và gia đình.', 'Đà Nẵng', 4, 3, NULL, 5000000, 20000000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Đà Nẵng – Hội An 4 ngày 3 đêm: biển, Bà Nà và phố cổ', 'Một ngày ở Bà Nà, một ngày ở Hội An, còn lại ở biển Mỹ Khê. Hợp với nhóm bạn và gia đình.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-208', 'Bảo tàng điêu khắc Chămpa', '02, đường 2 tháng 9, Quận Hải Châu, Thành phố Đà Nẵng', 16.0604000, 108.2235000, '08:30', '10:00', 240000, NULL, 'Bộ sưu tập điêu khắc Chăm lớn nhất thế giới.'),
  (@d, 2, 'PLACE', 'VNT-DEST-422', 'Thành Điện Hải', 'Quận Hải Châu, Thành phố Đà Nẵng', 16.0763253, 108.2217608, '10:15', '11:25', 0, NULL, 'Thành cổ giữa lòng thành phố.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 16.0763253, 108.2217608, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-954', 'Chùa Linh Ứng Sơn Trà', 'Khu vực Bãi Bụt, bán đảo Sơn Trà, Sơn Trà, Quận Sơn Trà, Thành phố Đà Nẵng', 16.1003000, 108.2778000, '13:50', '15:00', 0, NULL, 'Tượng Phật Quan Âm cao 67 m nhìn ra biển.'),
  (@d, 5, 'PLACE', 'seed-place-my-khe', 'Bãi biển Mỹ Khê', 'Phước Mỹ, Sơn Trà, Đà Nẵng', 16.0598000, 108.2456000, '15:30', '17:45', 0, NULL, 'Tắm biển buổi chiều.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 16.0598000, 108.2456000, '18:30', '19:30', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-D48A5729', 'Cầu Rồng Đà Nẵng', 'Đường Nguyễn Văn Linh, Quận Hải Châu, Thành phố Đà Nẵng', 16.0611000, 108.2275000, '19:45', '20:45', 0, NULL, 'Cầu phun lửa, phun nước tối thứ Bảy và Chủ nhật.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 16.0611000, 108.2275000, '21:00', '22:00', 2280000, '460.000 – 680.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.9977000, 107.9881000, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-AREA-7', 'Khu du lịch Sunworld Bà Nà Hills', 'Hòa Ninh, Hòa Vang, TP Đà Nẵng, Huyện Hòa Vang, Thành phố Đà Nẵng', 15.9977000, 107.9881000, '09:30', '16:30', 3800000, NULL, 'Đi cáp treo, Cầu Vàng, làng Pháp; ăn trưa trong khu.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.9977000, 107.9881000, '18:30', '19:30', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 4, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.9977000, 107.9881000, '21:00', '22:00', 2280000, '460.000 – 680.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 16.0033000, 108.2633000, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-16', 'Ngũ Hành Sơn', 'Quận Ngũ Hành Sơn, Thành phố Đà Nẵng', 16.0033000, 108.2633000, '08:55', '10:55', 160000, NULL, 'Leo núi Thủy Sơn, thăm hang động và chùa.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 16.0033000, 108.2633000, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-1286', 'Hội Quán Phước Kiến', '46 Trần Phú, Hội An, Thành phố Đà Nẵng', 15.8774120, 108.3306003, '13:30', '14:20', 320000, NULL, 'Hội quán của người Hoa ở phố cổ.'),
  (@d, 5, 'PLACE', 'VNT-DEST-1287', 'Nhà cổ Phùng Hưng', '4 Nguyễn Thị Minh Khai, Hội An, Thành phố Đà Nẵng', 15.8772000, 108.3259000, '14:30', '15:25', 320000, NULL, 'Nhà cổ hơn 200 năm tuổi.'),
  (@d, 6, 'PLACE', 'VNT-DEST-83', 'Làng rau Trà Quế', 'Thôn Trà Quế, Thành phố Hội An, Quảng Nam', 15.9036000, 108.3364000, '15:45', '17:20', 140000, NULL, 'Đạp xe, thử trồng rau cùng người dân.'),
  (@d, 7, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.9036000, 108.3364000, '18:30', '19:30', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 8, 'PLACE', 'VNT-DEST-109', 'Khu phố cổ Hội An', 'Thành phố Hội An, Quảng Nam', 15.8775000, 108.3280000, '19:50', '20:50', 320000, NULL, 'Phố cổ lên đèn lồng.'),
  (@d, 9, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.8775000, 108.3280000, '21:00', '22:00', 2280000, '460.000 – 680.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 4);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.8758000, 108.3686000, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-950', 'Rừng dừa Bảy Mẫu', 'thôn Thanh Nhứt, Thanh Tam, Vạn Lăng, Thành phố Hội An, Quảng Nam', 15.8758000, 108.3686000, '08:55', '10:30', 120000, NULL, 'Đi thuyền thúng trong rừng dừa.'),
  (@d, 3, 'PLACE', 'VNT-DEST-112', 'Làng gốm Thanh Hà', 'Thành phố Hội An, Quảng Nam', 15.8794000, 108.3005000, '10:55', '11:45', 140000, NULL, 'Tự tay nặn gốm.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Nẵng (vị trí ước tính trước khi chọn)', 15.8794000, 108.3005000, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-952', 'Bảo tàng Mỹ Thuật Đà Nẵng', '78 Lê Duẩn, Quận Hải Châu, Thành phố Đà Nẵng', 16.0717000, 108.2185000, '14:15', '15:45', 80000, NULL, 'Tranh, tượng của nghệ sĩ miền Trung.');

-- 9. Quy Nhơn
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Quy Nhơn 3 ngày 2 đêm: Kỳ Co, Eo Gió và tháp Chăm', 'Một ngày ở biển Nhơn Lý, một ngày đi tháp Chăm và bảo tàng Quang Trung.', 'Quy Nhơn', 3, 2, NULL, 3200000, 12800000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Quy Nhơn 3 ngày 2 đêm: Kỳ Co, Eo Gió và tháp Chăm', 'Một ngày ở biển Nhơn Lý, một ngày đi tháp Chăm và bảo tàng Quang Trung.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-7CA153F0', 'Tháp Đôi (Tháp Hưng Thạnh)', 'Đường Trần Hưng Đạo, phường Quy Nhơn, Gia Lai', 13.7877288, 109.2113286, '08:00', '09:00', 0, NULL, 'Hai ngọn tháp Chăm ngay trong phố.'),
  (@d, 2, 'PLACE', 'VNT-DEST-913', 'Bảo tàng Tổng hợp', '26 Nguyễn Huệ, Quy Nhơn, Thành phố Qui Nhơn, Gia Lai', 13.7705760, 109.2333790, '09:20', '10:45', 0, NULL, 'Hiện vật Chăm Pa và lịch sử địa phương.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.7705760, 109.2333790, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-BB024DCC', 'Khu du lịch Ghềnh Ráng Tiên Sa', 'Đường Hàn Mặc Tử, phường Quy Nhơn Nam, Gia Lai', 13.7423130, 109.2158120, '13:30', '15:10', 0, NULL, 'Bãi Trứng, đường ven biển rợp bóng cây.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-05D2C580', 'Mộ Hàn Mặc Tử', '64 Hàn Mặc Tử, phường Quy Nhơn Nam, Gia Lai', 13.7440480, 109.2135460, '15:20', '16:10', 0, NULL, 'Mộ nhà thơ trên đồi nhìn ra biển.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.7440480, 109.2135460, '18:30', '19:30', 840000, '170.000 – 250.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-F23D3B60', 'Chợ đêm Quy Nhơn', '86 Lê Duẩn, phường Quy Nhơn, Gia Lai', 13.7644200, 109.2211040, '19:45', '20:45', 0, NULL, 'Ăn hải sản và đồ nướng.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.7644200, 109.2211040, '21:00', '22:00', 2560000, '510.000 – 770.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.8501400, 109.2918100, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-989E9A80', 'Bãi Kỳ Co', 'Xã Nhơn Lý cũ, phường Quy Nhơn Đông, Gia Lai', 13.8501400, 109.2918100, '09:25', '11:20', 400000, NULL, 'Bãi biển nước trong xanh, đi ca nô hoặc xe trung chuyển.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.8501400, 109.2918100, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-1FD01AEB', 'Eo Gió', 'Xã Nhơn Lý cũ, phường Quy Nhơn Đông, Gia Lai', 13.8861100, 109.2925930, '13:40', '15:00', 120000, NULL, 'Đường đi bộ ven vách đá.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-A3C062A5', 'Tịnh xá Ngọc Hòa', 'Xã Nhơn Lý cũ, phường Quy Nhơn Đông, Gia Lai', 13.8857560, 109.2913060, '15:10', '16:10', 0, NULL, 'Tượng Quan Âm đôi hướng ra biển.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.8857560, 109.2913060, '18:30', '19:30', 840000, '170.000 – 250.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.8857560, 109.2913060, '21:00', '22:00', 2560000, '510.000 – 770.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.8684240, 109.1352190, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-E136B526', 'Tháp Bánh Ít', 'Thôn Đại Lộc, xã Tuy Phước Bắc, Gia Lai', 13.8684240, 109.1352190, '09:15', '10:30', 60000, NULL, 'Cụm tháp Chăm trên đồi cao.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-9670340E', 'Chùa Thiên Hưng', 'Phường An Nhơn Đông, Gia Lai', 13.9124930, 109.0943120, '10:55', '11:40', 0, NULL, 'Ngôi chùa có kiến trúc tháp nhiều tầng.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Quy Nhơn (vị trí ước tính trước khi chọn)', 13.9124930, 109.0943120, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-2D3AFBC6', 'Bảo tàng Quang Trung', 'Khối 1, thị trấn Phú Phong cũ, xã Tây Sơn, Gia Lai', 13.9205620, 108.9208410, '13:50', '15:30', 120000, NULL, 'Võ cổ truyền, trống trận Tây Sơn.');

-- 10. Nha Trang
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Nha Trang 3 ngày 2 đêm: biển xanh và tháp Chăm', 'Buổi sáng đi biển, buổi chiều thăm di tích. Tour đảo mua riêng, nên đặt trước một ngày.', 'Nha Trang', 3, 2, NULL, 3500000, 7000000, 2, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Nha Trang 3 ngày 2 đêm: biển xanh và tháp Chăm', 'Buổi sáng đi biển, buổi chiều thăm di tích. Tour đảo mua riêng, nên đặt trước một ngày.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-510', 'Tháp Bà Ponagar', 'Đường 2 tháng 4, Bắc Nha Trang, Thành phố Nha Trang, Khánh Hoà', 12.2653665, 109.1953678, '08:00', '09:20', 60000, NULL, 'Tháp Chăm hơn một nghìn năm tuổi.'),
  (@d, 2, 'PLACE', 'VNT-DEST-1265', 'Hòn Chồng', 'cách trung tâm thành phố khoảng 3km về phía Đông Bắc, Bắc Nha Trang, Khánh Hoà', 12.2729200, 109.2064934, '09:40', '11:30', 44000, NULL, 'Ghềnh đá lớn nhìn ra vịnh.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2729200, 109.2064934, '12:00', '13:00', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-295', 'Viện Hải Dương Học', 'Số 1 Cầu Đá, Thành phố Nha Trang, Khánh Hoà', 12.2076688, 109.2144946, '13:30', '15:30', 80000, NULL, 'Xem sinh vật biển, hợp với trẻ em.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2076688, 109.2144946, '18:30', '19:30', 460000, '180.000 – 280.000 đ / người', NULL),
  (@d, 6, 'PLACE', 'VNT-CURATED-9AD05FDD', 'Tháp Trầm Hương (Quảng trường 2/4)', 'Quảng trường 2/4, đường Trần Phú, phường Nha Trang, Khánh Hòa', 12.2404040, 109.1969225, '19:45', '20:45', 0, NULL, 'Quảng trường bên biển, gió mát buổi tối.'),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2404040, 109.1969225, '21:00', '22:00', 1360000, '540.000 – 820.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2465190, 109.1894980, '07:30', '08:30', 200000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-393', 'Vịnh Nha Trang', 'Thành phố Nha Trang, Khánh Hoà', 12.2465190, 109.1894980, '08:45', '11:30', 0, NULL, 'Đi tàu ngắm vịnh, lặn ngắm san hô.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2465190, 109.1894980, '12:00', '13:00', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-415', 'Thành cổ Diên Khánh', 'Huyện Khánh Vĩnh, Khánh Hoà', 12.2555679, 109.0909266, '14:00', '15:10', 0, NULL, 'Thành cổ thời Nguyễn.'),
  (@d, 5, 'PLACE', 'VNT-DEST-379', 'Đền thờ Trần Quý Cáp', 'Diên Khánh, Huyện Diên Khánh, Khánh Hoà', 12.2561446, 109.1034038, '15:25', '16:25', 0, NULL, 'Đền thờ chí sĩ Trần Quý Cáp.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2561446, 109.1034038, '18:30', '19:30', 460000, '180.000 – 280.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2561446, 109.1034038, '21:00', '22:00', 1360000, '540.000 – 820.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2501803, 109.1801753, '07:30', '08:30', 200000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-2C638691', 'Chùa Long Sơn (chùa Phật Trắng)', '22 đường 23 Tháng 10, Nha Trang, Khánh Hòa', 12.2501803, 109.1801753, '08:45', '10:00', 0, NULL, 'Tượng Phật trắng trên đồi Trại Thủy.'),
  (@d, 3, 'PLACE', 'VNT-DEST-416', 'Nhà thờ Đá Nha Trang', 'Thành phố Nha Trang, Khánh Hoà', 12.2636830, 109.1821580, '10:20', '11:20', 0, NULL, 'Nhà thờ xây bằng đá trên đồi.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Nha Trang (vị trí ước tính trước khi chọn)', 12.2636830, 109.1821580, '12:00', '13:00', 360000, '140.000 – 220.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-1EE8616D', 'Chợ Đầm', 'Đường Bến Chợ, phường Nha Trang, Khánh Hòa', 12.2549514, 109.1918164, '13:30', '15:00', 0, NULL, 'Mua hải sản khô và quà.');

-- 11. Đà Lạt
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Đà Lạt 3 ngày 2 đêm: Langbiang, thác Datanla và chợ đêm', 'Ngày đầu trong phố, hai ngày sau ra ngoại ô. Trời lạnh về tối, nên mang áo khoác.', 'Đà Lạt', 3, 2, NULL, 3000000, 6000000, 2, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Đà Lạt 3 ngày 2 đêm: Langbiang, thác Datanla và chợ đêm', 'Ngày đầu trong phố, hai ngày sau ra ngoại ô. Trời lạnh về tối, nên mang áo khoác.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-419D00B9', 'Ga Đà Lạt', 'Số 1 Quang Trung, Phường 9, Thành phố Đà Lạt, Lâm Đồng', 11.9418000, 108.4547000, '08:00', '09:15', 100000, NULL, 'Nhà ga cổ, chụp ảnh với đầu tàu hơi nước.'),
  (@d, 2, 'PLACE', 'VNT-DEST-444', 'Nhà thờ Đà Lạt', 'Số 13 đường Trần Phú, Thành phố Đà Lạt, Lâm Đồng', 11.9365000, 108.4375000, '09:35', '10:45', 0, NULL, 'Nhà thờ Con Gà trăm năm tuổi.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9365000, 108.4375000, '12:00', '13:00', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-E27ACBB7', 'Dinh III Bảo Đại', '01 Triệu Việt Vương, phường Xuân Hương - Đà Lạt, Lâm Đồng', 11.9300500, 108.4296700, '13:30', '14:45', 60000, NULL, 'Dinh thự mùa hè của vua Bảo Đại.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-E2A560B3', 'Biệt thự Hằng Nga (Crazy House)', '03 Huỳnh Thúc Kháng, phường Xuân Hương - Đà Lạt, Lâm Đồng', 11.9345600, 108.4305100, '15:00', '16:15', 120000, NULL, 'Ngôi nhà có hình cây cổ thụ kỳ lạ.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9345600, 108.4305100, '18:30', '19:30', 340000, '140.000 – 200.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'seed-place-cho-dem-da-lat', 'Chợ đêm Đà Lạt', 'Nguyễn Thị Minh Khai, Đà Lạt', 11.9424000, 108.4368000, '19:45', '20:45', 0, NULL, 'Ăn bánh tráng nướng, uống sữa đậu nành nóng.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9424000, 108.4368000, '21:00', '22:00', 1020000, '410.000 – 610.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 12.0468000, 108.4384000, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-193', 'Núi Lang Bian', 'Nằm ở phía bắc thành phố Đà Lạt 12km, Lang Biang - Đà Lạt, Huyện Lạc Dương, Lâm Đồng', 12.0468000, 108.4384000, '08:55', '11:10', 100000, NULL, 'Đi xe jeep lên đỉnh Ra-đa.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 12.0468000, 108.4384000, '12:00', '13:00', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-159', 'Thung lũng Tình yêu', 'Thành phố Đà Lạt, Lâm Đồng', 11.9776000, 108.4496000, '13:30', '15:45', 500000, NULL, 'Vườn hoa và hồ Đa Thiện.'),
  (@d, 5, 'PLACE', 'VNT-DEST-36', 'Vườn hoa Đà Lạt', 'Số 2 Phù Đổng Thiên Vương, Thành phố Đà Lạt, Lâm Đồng', 11.9488000, 108.4480000, '16:05', '17:30', 200000, NULL, 'Vườn hoa thành phố bên hồ.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9488000, 108.4480000, '18:30', '19:30', 340000, '140.000 – 200.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'seed-place-ho-xuan-huong', 'Hồ Xuân Hương', 'Phường 1, Đà Lạt', 11.9404000, 108.4380000, '19:40', '20:40', 0, NULL, 'Dạo quanh hồ buổi tối.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9404000, 108.4380000, '21:00', '22:00', 1020000, '410.000 – 610.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.9012400, 108.4489800, '07:30', '08:30', 160000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-FB455F72', 'Thác Datanla', 'Quốc lộ 20, đèo Prenn, phường Xuân Hương - Đà Lạt, Lâm Đồng', 11.9012400, 108.4489800, '08:50', '10:30', 100000, NULL, 'Máng trượt xuyên rừng xuống thác.'),
  (@d, 3, 'PLACE', 'VNT-DEST-77', 'Hồ Tuyền Lâm', 'Nằm cách trung tâm thành phố Đà Lạt 5km về hướng nam, Thành phố Đà Lạt, Lâm Đồng', 11.8962000, 108.4278000, '10:45', '11:40', 0, NULL, 'Hồ yên tĩnh giữa rừng thông.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Đà Lạt (vị trí ước tính trước khi chọn)', 11.8962000, 108.4278000, '12:00', '13:00', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-1019', 'Chùa Linh Phước', '120 Tự Phước, Thành phố Đà Lạt, Lâm Đồng', 11.9443000, 108.4995000, '13:50', '15:15', 0, NULL, 'Chùa ghép từ hàng triệu mảnh sành.');

-- 12. TP Hồ Chí Minh
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'TP. Hồ Chí Minh 3 ngày 2 đêm: trung tâm và Địa đạo Củ Chi', 'Di tích ở Quận 1 ngày đầu, ngày hai đi Củ Chi, ngày ba mua sắm và bảo tàng.', 'TP Hồ Chí Minh', 3, 2, NULL, 3000000, 12000000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'TP. Hồ Chí Minh 3 ngày 2 đêm: trung tâm và Địa đạo Củ Chi', 'Di tích ở Quận 1 ngày đầu, ngày hai đi Củ Chi, ngày ba mua sắm và bảo tàng.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-214', 'Dinh Độc Lập', '106 Nguyễn Du, Quận 1, Thành phố Hồ Chí Minh', 10.7769942, 106.6953021, '08:00', '09:40', 320000, NULL, 'Nơi kết thúc chiến tranh năm 1975.'),
  (@d, 2, 'PLACE', 'VNT-DEST-495', 'Bảo tàng chứng tích chiến tranh', 'Số 28 Võ Văn Tần, Xuân Hòa, Quận 3, Thành phố Hồ Chí Minh', 10.7795106, 106.6920916, '09:55', '11:40', 240000, NULL, 'Hình ảnh và hiện vật chiến tranh.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7795106, 106.6920916, '12:00', '13:00', 560000, '110.000 – 170.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-343A93BA', 'Bưu điện Trung tâm Sài Gòn', '02 Công xã Paris, phường Sài Gòn, TP. Hồ Chí Minh', 10.7799129, 106.6999020, '13:30', '14:15', 0, NULL, 'Tòa nhà kiểu Pháp, gửi bưu thiếp.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-309939BA', 'Đường sách Thành phố Hồ Chí Minh', 'Đường Nguyễn Văn Bình, phường Sài Gòn, TP. Hồ Chí Minh', 10.7805644, 106.6998246, '14:20', '15:40', 0, NULL, 'Đọc sách, uống cà phê dưới tán cây.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7805644, 106.6998246, '18:30', '19:30', 720000, '140.000 – 220.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-DEST-389', 'Phố đi bộ Nguyễn Huệ', 'Sài Gòn, Quận 1, Thành phố Hồ Chí Minh', 10.7738229, 106.7036792, '19:45', '20:45', 0, NULL, 'Phố đi bộ ra sông Sài Gòn.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7738229, 106.7036792, '21:00', '22:00', 2160000, '430.000 – 650.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 11.1463927, 106.4594400, '07:30', '08:30', 320000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-72', 'Ðịa đạo Củ Chi', 'Huyện Củ Chi, Thành phố Hồ Chí Minh', 11.1463927, 106.4594400, '10:20', '11:45', 0, NULL, 'Chui thử địa đạo, ăn khoai mì luộc.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 11.1463927, 106.4594400, '12:00', '13:00', 560000, '110.000 – 170.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-DEST-429', 'Chợ Bình Tây', 'Số 57A Tháp Mười, Bình Tây, Quận 6, Thành phố Hồ Chí Minh', 10.7493638, 106.6510455, '15:15', '16:30', 0, NULL, 'Chợ đầu mối của người Hoa ở Chợ Lớn.'),
  (@d, 5, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7493638, 106.6510455, '18:30', '19:30', 720000, '140.000 – 220.000 đ / người', NULL),
  (@d, 6, 'PLACE', 'VNT-CURATED-C486D40A', 'Bến Bạch Đằng', '02 Tôn Đức Thắng, phường Sài Gòn, TP. Hồ Chí Minh', 10.7731999, 106.7067289, '19:45', '20:45', 0, NULL, 'Ngắm thành phố lên đèn bên sông.'),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7731999, 106.7067289, '21:00', '22:00', 2160000, '430.000 – 650.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7699472, 106.6992162, '07:30', '08:30', 320000, '60.000 – 100.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-432', 'Bảo tàng Mỹ thuật Tp. Hồ Chí Minh', 'Số 97A Phó Ðức Chính, Quận 1, Thành phố Hồ Chí Minh', 10.7699472, 106.6992162, '08:45', '10:15', 240000, NULL, 'Biệt thự cổ trưng bày mỹ thuật Việt Nam.'),
  (@d, 3, 'PLACE', 'VNT-DEST-592', 'Chợ Bến Thành', 'Cửa Nam – Chợ Bến Thành, Phường Bến Thành, Quận 1, Bến Thành, Quận 1, Thành phố Hồ Chí Minh', 10.7725168, 106.6980208, '10:30', '11:45', 0, NULL, 'Mua quà và ăn vặt.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực TP Hồ Chí Minh (vị trí ước tính trước khi chọn)', 10.7725168, 106.6980208, '12:00', '13:00', 560000, '110.000 – 170.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-481', 'Thảo Cầm Viên', 'Số 2B Nguyễn Bỉnh Khiêm, Quận 1, Thành phố Hồ Chí Minh', 10.7873344, 106.7050566, '13:30', '15:00', 0, NULL, 'Vườn thú lâu đời, hợp với trẻ em.'),
  (@d, 6, 'PLACE', 'VNT-DEST-591', 'Bảo tàng Lịch sử thành phố Hồ Chí Minh', '02 Nguyễn Bỉnh Khiêm, P. Bến Nghé, Quận 1, Sài Gòn, Quận 1, Thành phố Hồ Chí Minh', 10.7880750, 106.7047291, '15:10', '16:30', 240000, NULL, 'Ngay cạnh Thảo Cầm Viên.');

-- 13. Vũng Tàu
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Vũng Tàu 2 ngày 1 đêm: biển cuối tuần', 'Đi nhẹ cuối tuần, nhiều thời gian tắm biển. Hợp với gia đình.', 'Vũng Tàu', 2, 1, NULL, 2000000, 8000000, 4, NULL, 'RELAXED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Vũng Tàu 2 ngày 1 đêm: biển cuối tuần', 'Đi nhẹ cuối tuần, nhiều thời gian tắm biển. Hợp với gia đình.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-3B7F8FDA', 'Tượng Chúa Kitô Vua', '2 Hạ Long, Vũng Tàu', 10.3265700, 107.0845261, '08:00', '09:30', 0, NULL, 'Leo bậc thang ngắm toàn cảnh biển.'),
  (@d, 2, 'PLACE', 'VNT-CURATED-D97FA595', 'Hải đăng Vũng Tàu', 'Núi Nhỏ, Vũng Tàu', 10.3366991, 107.0770099, '09:50', '11:00', 0, NULL, 'Ngọn hải đăng cổ trên Núi Nhỏ.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Vũng Tàu (vị trí ước tính trước khi chọn)', 10.3366991, 107.0770099, '12:00', '13:00', 640000, '130.000 – 190.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-558830C9', 'Bạch Dinh', '4 Trần Phú, Vũng Tàu', 10.3508458, 107.0686614, '13:30', '14:45', 0, NULL, 'Biệt thự trắng từ thời Pháp.'),
  (@d, 5, 'PLACE', 'VNT-CURATED-E49B0750', 'Bãi Trước', 'Đường Quang Trung, Vũng Tàu', 10.3434006, 107.0741987, '16:00', '17:45', 0, NULL, 'Ngắm hoàng hôn ở Bãi Trước.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Vũng Tàu (vị trí ước tính trước khi chọn)', 10.3434006, 107.0741987, '18:30', '19:30', 800000, '160.000 – 240.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Vũng Tàu (vị trí ước tính trước khi chọn)', 10.3434006, 107.0741987, '21:00', '22:00', 3200000, '640.000 – 960.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Vũng Tàu (vị trí ước tính trước khi chọn)', 10.3453959, 107.1000134, '07:30', '08:30', 360000, '70.000 – 110.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-4DB0E2CD', 'Bãi Sau (Bãi Thùy Vân)', 'Đường Thùy Vân, Vũng Tàu', 10.3453959, 107.1000134, '08:45', '10:45', 0, NULL, 'Tắm biển buổi sáng.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-3694F47E', 'Đình Thắng Tam', '77A Hoàng Hoa Thám, Vũng Tàu', 10.3401301, 107.0829598, '11:00', '11:40', 0, NULL, 'Đình thờ của ngư dân, có Lăng Ông Nam Hải.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Vũng Tàu (vị trí ước tính trước khi chọn)', 10.3401301, 107.0829598, '12:00', '13:00', 640000, '130.000 – 190.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-E851A496', 'Niết Bàn Tịnh Xá', 'Đường Hạ Long, Vũng Tàu', 10.3306466, 107.0768547, '13:30', '14:20', 0, NULL, 'Ngôi chùa có tượng Phật nằm bên sườn núi.'),
  (@d, 6, 'PLACE', 'VNT-DEST-67', 'Thích ca Phật Đài', 'Thành phố Vũng Tàu, Bà Rịa - Vũng Tàu', 10.3744292, 107.0706677, '14:45', '15:45', 0, NULL, 'Tượng Phật lớn trên Núi Lớn.');

-- 14. Cần Thơ
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Cần Thơ 2 ngày 1 đêm: chợ nổi Cái Răng và miệt vườn', 'Dậy sớm đi chợ nổi, chiều thăm nhà cổ, hôm sau vào vườn trái cây.', 'Cần Thơ', 2, 1, NULL, 2200000, 8800000, 4, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Cần Thơ 2 ngày 1 đêm: chợ nổi Cái Răng và miệt vườn', 'Dậy sớm đi chợ nổi, chiều thăm nhà cổ, hôm sau vào vườn trái cây.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-DEST-545', 'Chợ nổi Cái Răng', 'Quận Cái Răng, Thành phố Cần Thơ', 10.0023890, 105.7443890, '06:00', '07:30', 0, NULL, 'Chợ họp từ sáng sớm, ăn sáng ngay trên ghe.'),
  (@d, 2, 'PLACE', 'VNT-DEST-145', 'Nhà cổ Bình Thủy', 'Đường Bùi Hữu Nghĩa, Bình Thủy, Quận Bình Thuỷ, Thành phố Cần Thơ', 10.0670816, 105.7495498, '08:15', '09:30', 0, NULL, 'Nhà cổ kiểu Pháp, từng là bối cảnh phim.'),
  (@d, 3, 'PLACE', 'VNT-DEST-391', 'Đình Bình Thủy', 'Bình Thủy, Quận Bình Thuỷ, Thành phố Cần Thơ', 10.0724958, 105.7523281, '09:45', '10:45', 0, NULL, 'Ngôi đình cổ bậc nhất Nam Bộ.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Cần Thơ (vị trí ước tính trước khi chọn)', 10.0724958, 105.7523281, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-57D578DE', 'Bảo tàng Cần Thơ', '01 Đại lộ Hòa Bình, Phường Tân An, Quận Ninh Kiều, Thành phố Cần Thơ', 10.0351656, 105.7868157, '13:30', '14:40', 0, NULL, 'Đời sống và văn hóa người Tây Đô.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Cần Thơ (vị trí ước tính trước khi chọn)', 10.0351656, 105.7868157, '18:30', '19:30', 880000, '180.000 – 260.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-F7102722', 'Chợ đêm Ninh Kiều', 'Đường Hai Bà Trưng, Phường Tân An, Quận Ninh Kiều, Thành phố Cần Thơ', 10.0321780, 105.7878800, '19:45', '20:45', 0, NULL, 'Ăn vặt, mua quà buổi tối.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Cần Thơ (vị trí ước tính trước khi chọn)', 10.0321780, 105.7878800, '21:00', '22:00', 3520000, '700.000 – 1.060.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Cần Thơ (vị trí ước tính trước khi chọn)', 9.9904208, 105.7039445, '07:30', '08:30', 400000, '80.000 – 120.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-270', 'Thiền viện Trúc Lâm Phương Nam', 'Huyện Phong Điền, Thành phố Cần Thơ', 9.9904208, 105.7039445, '08:55', '10:15', 0, NULL, 'Thiền viện lớn nhất miền Tây.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-3A559718', 'Làng du lịch Mỹ Khánh', '335 Lộ Vòng Cung, Xã Mỹ Khánh, Huyện Phong Điền, Thành phố Cần Thơ', 9.9907826, 105.7061945, '10:30', '11:35', 0, NULL, 'Vườn trái cây, trò chơi dân gian.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Cần Thơ (vị trí ước tính trước khi chọn)', 9.9907826, 105.7061945, '12:00', '13:00', 680000, '140.000 – 200.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-DEST-382', 'Chùa Ông', 'Số 32 Hai Bà Trưng, Ninh Kiều, Quận Ninh Kiều, Thành phố Cần Thơ', 10.0341908, 105.7884804, '13:40', '14:30', 0, NULL, 'Chùa của người Hoa bên bến Ninh Kiều.'),
  (@d, 6, 'PLACE', 'VNT-DEST-431', 'Bến Ninh Kiều', 'Ninh Kiều, Quận Ninh Kiều, Thành phố Cần Thơ', 10.0341940, 105.7876110, '14:40', '16:00', 0, NULL, 'Hóng gió bên sông Hậu.');

-- 15. Phú Quốc
INSERT INTO trips (owner_id, title, description, destination, day_count, night_count, budget_min, budget_max, budget, party_size, interests, travel_style, status, is_published)
VALUES (@vm, 'Phú Quốc 4 ngày 3 đêm: Bãi Sao, Hòn Thơm và chợ đêm', 'Đi dần từ trung tâm xuống nam đảo rồi lên bắc đảo để đỡ chạy xe.', 'Phú Quốc', 4, 3, NULL, 6000000, 12000000, 2, NULL, 'BALANCED', 'DRAFT', FALSE);
SET @t = LAST_INSERT_ID();
INSERT INTO trip_members (trip_id, user_id, role, status) VALUES (@t, @vm, 'OWNER', 'ACTIVE');
INSERT INTO recommended_trips (trip_id, shared_by, title, summary, status) VALUES (@t, @vm, 'Phú Quốc 4 ngày 3 đêm: Bãi Sao, Hòn Thơm và chợ đêm', 'Đi dần từ trung tâm xuống nam đảo rồi lên bắc đảo để đỡ chạy xe.', 'VISIBLE');
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 1);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'PLACE', 'VNT-CURATED-0A40C26C', 'Dinh Cậu Phú Quốc', 'Khu phố 2, Phường Dương Đông, Thành phố Phú Quốc, Kiên Giang', 10.2171000, 103.9562000, '08:30', '09:20', 0, NULL, 'Dinh trên mỏm đá nhìn ra biển.'),
  (@d, 2, 'PLACE', 'VNT-CURATED-ECD31479', 'Bảo tàng Cội Nguồn Phú Quốc', '149 Trần Hưng Đạo, Phường Dương Đông, Thành phố Phú Quốc, Kiên Giang', 10.1928451, 103.9673178, '09:35', '11:00', 40000, NULL, 'Lịch sử và sản vật của đảo.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.1928451, 103.9673178, '12:00', '13:00', 460000, '180.000 – 280.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-A072B070', 'Khu du lịch Suối Tranh', 'Ấp Suối Mây, Xã Dương Tơ, Thành phố Phú Quốc, Kiên Giang', 10.1766570, 104.0125221, '13:30', '15:00', 60000, NULL, 'Suối giữa rừng, đi bộ nhẹ.'),
  (@d, 5, 'PLACE', 'VNT-DEST-456', 'Làng chài Hàm Ninh', 'Thành phố Phú Quốc, An Giang', 10.1809348, 104.0484610, '15:20', '16:45', 0, NULL, 'Làng chài, nơi bán ghẹ tươi.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.1809348, 104.0484610, '18:30', '19:30', 600000, '240.000 – 360.000 đ / người', NULL),
  (@d, 7, 'PLACE', 'VNT-CURATED-8BBF5B39', 'Chợ đêm Phú Quốc', 'Đường Bạch Đằng, Phường Dương Đông, Thành phố Phú Quốc, Kiên Giang', 10.2159752, 103.9603565, '19:45', '20:45', 0, NULL, 'Ăn hải sản, kem cuộn, đậu phộng Chou Chou.'),
  (@d, 8, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.2159752, 103.9603565, '21:00', '22:00', 1560000, '620.000 – 940.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 2);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.0442000, 104.0189000, '07:30', '08:30', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-51', 'Nhà tù Phú Quốc', 'Thành phố Phú Quốc, An Giang', 10.0442000, 104.0189000, '09:15', '10:30', 0, NULL, 'Di tích nhà tù thời chiến.'),
  (@d, 3, 'PLACE', 'VNT-CURATED-156AFFCE', 'Chùa Hộ Quốc', 'Ấp Suối Lớn, Xã Dương Tơ, Thành phố Phú Quốc, Kiên Giang', 10.1101300, 104.0288900, '10:55', '11:40', 0, NULL, 'Ngôi chùa lưng tựa núi, mặt hướng biển.'),
  (@d, 4, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.1101300, 104.0288900, '12:00', '13:00', 460000, '180.000 – 280.000 đ / người', NULL),
  (@d, 5, 'PLACE', 'VNT-CURATED-0C104A87', 'Bãi Sao Phú Quốc', 'Phường An Thới, Thành phố Phú Quốc, Kiên Giang', 10.0563000, 104.0357000, '13:40', '16:00', 0, NULL, 'Bãi cát trắng mịn đẹp nhất đảo.'),
  (@d, 6, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.0563000, 104.0357000, '18:30', '19:30', 600000, '240.000 – 360.000 đ / người', NULL),
  (@d, 7, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.0563000, 104.0357000, '21:00', '22:00', 1560000, '620.000 – 940.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 3);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 9.9547000, 104.0175000, '07:30', '08:30', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-DEST-694', 'Hòn Thơm', 'Hòn Thơm, còn được gọi là Đảo Dứa, là hòn đảo lớn nhất thuộc quần đảo An Thới, Thành phố Phú Quốc, An Giang', 9.9547000, 104.0175000, '09:30', '16:00', 1700000, NULL, 'Cáp treo vượt biển, công viên nước; ăn trưa trong khu.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_DINNER', 'Ăn tối (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 9.9547000, 104.0175000, '18:30', '19:30', 600000, '240.000 – 360.000 đ / người', NULL),
  (@d, 4, 'STAY', 'PENDING_LODGING', 'Nghỉ ngơi tại Khách sạn / Nhà nghỉ (Chưa chọn nơi lưu trú)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 9.9547000, 104.0175000, '21:00', '22:00', 1560000, '620.000 – 940.000 đ / người', NULL);
INSERT INTO itinerary_days (trip_id, day_number) VALUES (@t, 4);
SET @d = LAST_INSERT_ID();
INSERT INTO activities (day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (@d, 1, 'MEAL', 'PENDING_MEAL_BREAKFAST', 'Ăn sáng (Chưa chọn quán)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.3283158, 103.8627633, '07:30', '08:30', 260000, '100.000 – 160.000 đ / người', NULL),
  (@d, 2, 'PLACE', 'VNT-CURATED-FFF502F1', 'Grand World Phú Quốc', 'Bãi Dài, Xã Gành Dầu, Thành phố Phú Quốc, Kiên Giang', 10.3283158, 103.8627633, '09:15', '11:15', 0, NULL, 'Khu phố kiểu Ý có kênh đào.'),
  (@d, 3, 'MEAL', 'PENDING_MEAL_LUNCH', 'Ăn trưa (Chưa chọn nhà hàng)', 'Khu vực Phú Quốc (vị trí ước tính trước khi chọn)', 10.3283158, 103.8627633, '12:00', '13:00', 460000, '180.000 – 280.000 đ / người', NULL),
  (@d, 4, 'PLACE', 'VNT-CURATED-445EEF64', 'Bãi Dài', 'Bãi Dài, xã Gành Dầu, đặc khu Phú Quốc, An Giang', 10.3380560, 103.8486180, '13:30', '15:30', 0, NULL, 'Bãi biển dài và vắng ở bắc đảo.');

COMMIT;
SELECT COUNT(*) AS sample_itineraries FROM recommended_trips WHERE shared_by = @vm;
