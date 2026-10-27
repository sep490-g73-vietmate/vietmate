-- =====================================================================
-- VietMate – sample data for development (MySQL 8.0.16+)
-- HOW TO USE: run database/vietmate.sql once (it creates the tables), then
-- run this file. It can be re-run at any time: it first empties every table
-- (except the reference data report_categories and ad_prices) and resets the
-- ids, so everyone on the team gets exactly the same data.
--
-- Every sample account signs in with the password:  Vietmate@123
--   admin@vietmate.vn      ADMIN
--   an.nguyen@gmail.com    TRAVELER, ID verified (can publish trips)
--   binh.tran@gmail.com    TRAVELER, ID verified
--   chi.le@gmail.com       TRAVELER, ID verification waiting for the Admin
--   dung.pham@gmail.com    TRAVELER, partner "Homestay Phố Núi" (advertising)
--   em.vo@gmail.com        TRAVELER, still owes money for the Đà Nẵng trip
--   giang.hoang@gmail.com  TRAVELER
--   hai.dang@gmail.com     TRAVELER
--   khoa.bui@gmail.com     TRAVELER, email NOT verified (sign-in blocked)
--   lan.do@gmail.com       TRAVELER, LOCKED by the Admin (with a reason)
--
-- Trip dates are relative to the day the script runs (CURDATE()), so
-- there is always one COMPLETED, one ONGOING and one UPCOMING public trip,
-- plus one DRAFT itinerary.
-- =====================================================================

SET NAMES utf8mb4;
USE vietmate;

SET @pw    = '$2a$10$sykpqxtMvcOTEXmMBIpEdOu724YBZjc5iYq6EtfzXXOQPYlDx/J/6';
SET @today = CURDATE();

-- ---------------------------------------------------------------------
-- Empty the tables (report_categories and ad_prices keep the rows from vietmate.sql)
-- ---------------------------------------------------------------------
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE ad_daily_stats;
TRUNCATE TABLE ad_clicks;
TRUNCATE TABLE ad_payments;
TRUNCATE TABLE ad_statements;
TRUNCATE TABLE ad_banners;
TRUNCATE TABLE partners;
TRUNCATE TABLE violation_reports;
TRUNCATE TABLE notifications;
TRUNCATE TABLE recommended_trips;
TRUNCATE TABLE companion_reviews;
TRUNCATE TABLE settlements;
TRUNCATE TABLE expense_shares;
TRUNCATE TABLE expenses;
TRUNCATE TABLE location_shares;
TRUNCATE TABLE group_notes;
TRUNCATE TABLE checklist_items;
TRUNCATE TABLE poll_votes;
TRUNCATE TABLE poll_options;
TRUNCATE TABLE polls;
TRUNCATE TABLE activity_suggestions;
TRUNCATE TABLE messages;
TRUNCATE TABLE comments;
TRUNCATE TABLE photos;
TRUNCATE TABLE posts;
TRUNCATE TABLE favorite_trips;
TRUNCATE TABLE join_requests;
TRUNCATE TABLE review_votes;
TRUNCATE TABLE itinerary_reviews;
TRUNCATE TABLE trip_criteria;
TRUNCATE TABLE owner_election_votes;
TRUNCATE TABLE owner_elections;
TRUNCATE TABLE invitations;
TRUNCATE TABLE trip_members;
TRUNCATE TABLE feasibility_checks;
TRUNCATE TABLE transports;
TRUNCATE TABLE budget_items;
TRUNCATE TABLE activities;
TRUNCATE TABLE itinerary_days;
TRUNCATE TABLE trips;
TRUNCATE TABLE places;
TRUNCATE TABLE id_verifications;
TRUNCATE TABLE user_settings;
TRUNCATE TABLE auth_tokens;
TRUNCATE TABLE travel_profiles;
TRUNCATE TABLE users;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- account
-- ---------------------------------------------------------------------

INSERT INTO users (id, email, username, full_name, phone_number, password_hash, avatar_url, role, status, lock_reason, locked_at, email_verified, is_verified, created_at) VALUES
  (1,  'admin@vietmate.vn',     'admin',      'Quản trị viên',   NULL,         @pw, NULL, 'ADMIN',    'ACTIVE', NULL, NULL, TRUE,  TRUE,  @today - INTERVAL 180 DAY),
  (2,  'an.nguyen@gmail.com',   'an.nguyen',  'Nguyễn Văn An',   '0901234567', @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  TRUE,  @today - INTERVAL 150 DAY),
  (3,  'binh.tran@gmail.com',   'binh.tran',  'Trần Thị Bình',   '0912345678', @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  TRUE,  @today - INTERVAL 140 DAY),
  (4,  'chi.le@gmail.com',      'chi.le',     'Lê Minh Chi',     NULL,         @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  FALSE, @today - INTERVAL 120 DAY),
  (5,  'dung.pham@gmail.com',   'dung.pham',  'Phạm Quốc Dũng',  '0987654321', @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  FALSE, @today - INTERVAL 100 DAY),
  (6,  'em.vo@gmail.com',       'em.vo',      'Võ Thị Em',       NULL,         @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  FALSE, @today - INTERVAL 90 DAY),
  (7,  'giang.hoang@gmail.com', 'giang.hoang','Hoàng Thu Giang', NULL,         @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  FALSE, @today - INTERVAL 60 DAY),
  (8,  'hai.dang@gmail.com',    'hai.dang',   'Đặng Văn Hải',    NULL,         @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, TRUE,  FALSE, @today - INTERVAL 45 DAY),
  (9,  'khoa.bui@gmail.com',    'khoa.bui',   'Bùi Anh Khoa',    NULL,         @pw, NULL, 'TRAVELER', 'ACTIVE', NULL, NULL, FALSE, FALSE, @today - INTERVAL 2 DAY),
  (10, 'lan.do@gmail.com',      'lan.do',     'Đỗ Ngọc Lan',     NULL,         @pw, NULL, 'TRAVELER', 'LOCKED',
       'Vi phạm: Harassment (báo cáo #2). Nhắn tin xúc phạm thành viên khác.', @today - INTERVAL 30 DAY, TRUE, FALSE, @today - INTERVAL 80 DAY);

-- interests: JSON array, the format ProfileService reads and writes.
-- date_of_birth and budget (VND per person per trip) feed the match score (GBR-21);
-- age is the deprecated column, kept in step until the profile pages use date_of_birth.
INSERT INTO travel_profiles (user_id, date_of_birth, age, gender, special_needs, interests, budget_level, budget, travel_style, bio) VALUES
  (1,  NULL,                       NULL, NULL,     NULL, '[]', NULL, NULL, NULL, NULL),
  (2,  @today - INTERVAL 27 YEAR, 27, 'MALE',   NULL, '["Biển","Ẩm thực","Chụp ảnh"]',     'MEDIUM', 5000000,  'BALANCED',    'Thích đi biển và săn ảnh hoàng hôn.'),
  (3,  @today - INTERVAL 25 YEAR, 25, 'FEMALE', NULL, '["Ẩm thực","Văn hóa","Cà phê"]',    'MEDIUM', 4500000,  'RELAXED',     'Mê cà phê và các món ăn địa phương.'),
  (4,  @today - INTERVAL 23 YEAR, 23, 'FEMALE', NULL, '["Leo núi","Cắm trại","Chụp ảnh"]', 'LOW',    2500000,  'ADVENTUROUS', 'Phượt thủ, đã đi hết các đèo phía Bắc.'),
  (5,  @today - INTERVAL 30 YEAR, 30, 'MALE',   'Đi cùng bố mẹ lớn tuổi', '["Lịch sử","Văn hóa"]', 'HIGH', 9000000, 'RELAXED', 'Thích tìm hiểu lịch sử các vùng đất.'),
  (6,  @today - INTERVAL 22 YEAR, 22, 'FEMALE', NULL, '["Biển","Lặn biển"]',               'LOW',    2000000,  'ADVENTUROUS', 'Sinh viên, thích du lịch tiết kiệm.'),
  (7,  @today - INTERVAL 28 YEAR, 28, 'FEMALE', NULL, '["Chụp ảnh","Cà phê","Mua sắm"]',   'MEDIUM', 4000000,  'BALANCED',    NULL),
  (8,  @today - INTERVAL 33 YEAR, 33, 'MALE',   NULL, '["Leo núi","Ẩm thực"]',             'MEDIUM', 3500000,  'ADVENTUROUS', 'Đi đâu cũng được, miễn là có bạn đồng hành.'),
  (9,  @today - INTERVAL 20 YEAR, 20, 'MALE',   NULL, '[]', NULL, NULL, NULL, NULL),
  (10, @today - INTERVAL 26 YEAR, 26, 'OTHER',  NULL, '["Mua sắm"]', 'HIGH', 10000000, 'RELAXED', NULL);

INSERT INTO user_settings (user_id, profile_visibility, show_phone_number, show_date_of_birth, show_past_trips, invite_permission) VALUES
  (1, 'PRIVATE',      FALSE, FALSE, FALSE, 'NOBODY'),
  (2, 'PUBLIC',       TRUE,  FALSE, TRUE,  'EVERYONE'),
  (3, 'PUBLIC',       FALSE, TRUE,  TRUE,  'EVERYONE'),
  (4, 'PUBLIC',       FALSE, FALSE, TRUE,  'TRIP_MEMBERS'),
  (5, 'TRIP_MEMBERS', TRUE,  FALSE, FALSE, 'TRIP_MEMBERS'),
  (6, 'PUBLIC',       FALSE, FALSE, TRUE,  'EVERYONE'),
  (7, 'PUBLIC',       FALSE, FALSE, TRUE,  'EVERYONE'),
  (8, 'PUBLIC',       FALSE, FALSE, TRUE,  'EVERYONE'),
  (9, 'PUBLIC',       FALSE, FALSE, TRUE,  'EVERYONE'),
  (10,'PRIVATE',      FALSE, FALSE, FALSE, 'NOBODY');

-- Photos of Chi's waiting request are in FileStorageService.ID_CARD_FOLDER (private, never served as static files)
INSERT INTO id_verifications (user_id, id_card_image_path, portrait_image_path, status, reviewed_by, reject_reason, reviewed_at, created_at) VALUES
  (2, NULL, NULL, 'APPROVED', 1, NULL, @today - INTERVAL 120 DAY, @today - INTERVAL 121 DAY),
  (3, NULL, NULL, 'APPROVED', 1, NULL, @today - INTERVAL 110 DAY, @today - INTERVAL 111 DAY),
  (5, NULL, NULL, 'REJECTED', 1, 'Ảnh CCCD bị mờ, vui lòng chụp lại.', @today - INTERVAL 20 DAY, @today - INTERVAL 21 DAY),
  (4, 'private/id-cards/4_id.jpg', 'private/id-cards/4_face.jpg', 'PENDING', NULL, NULL, NULL, NOW() - INTERVAL 6 HOUR);

-- ---------------------------------------------------------------------
-- place (every place used by an activity is first saved here – GBR-04, rule 19)
--   PLACE_DB = team place database (has a Qdrant vector); GOOGLE = found through the Places API
-- ---------------------------------------------------------------------

INSERT INTO places (id, google_place_id, source, name, address, province, place_type, latitude, longitude, description, ticket_price, rating, opening_hours, business_status, vector_id, hours_refreshed_at) VALUES
  (1,  'seed-place-my-khe',        'PLACE_DB', 'Bãi biển Mỹ Khê',        'Phước Mỹ, Sơn Trà, Đà Nẵng',        'Đà Nẵng',  'ATTRACTION', 16.0600000, 108.2470000, 'Bãi biển cát trắng dài, nổi tiếng nhất Đà Nẵng.',      0,      4.7, NULL, 'OPERATIONAL', 'qd-0001', @today - INTERVAL 41 DAY),
  (2,  'seed-place-cho-con',       'GOOGLE',   'Chợ Cồn',                '290 Hùng Vương, Hải Châu, Đà Nẵng', 'Đà Nẵng',  'MARKET',     16.0680000, 108.2140000, NULL,                                                  NULL,   4.3, '{"periods":[{"open":{"day":1,"hour":6,"minute":0},"close":{"day":1,"hour":22,"minute":0}}]}', 'OPERATIONAL', NULL, @today - INTERVAL 41 DAY),
  (3,  'seed-place-ba-na',         'PLACE_DB', 'Sun World Bà Nà Hills',  'Hòa Vang, Đà Nẵng',                 'Đà Nẵng',  'ATTRACTION', 15.9977000, 107.9880000, 'Khu du lịch trên núi với Cầu Vàng.',                    900000, 4.6, NULL, 'OPERATIONAL', 'qd-0002', @today - INTERVAL 41 DAY),
  (4,  'seed-place-pho-co-hoi-an', 'PLACE_DB', 'Phố cổ Hội An',          'Minh An, Hội An, Quảng Nam',        'Quảng Nam','ATTRACTION', 15.8770000, 108.3280000, 'Di sản văn hóa thế giới với nhà cổ và đèn lồng.',       120000, 4.8, NULL, 'OPERATIONAL', 'qd-0003', @today - INTERVAL 41 DAY),
  (5,  'seed-place-ho-xuan-huong', 'PLACE_DB', 'Hồ Xuân Hương',          'Phường 1, Đà Lạt',                  'Lâm Đồng', 'ATTRACTION', 11.9420000, 108.4410000, 'Hồ nước trung tâm thành phố Đà Lạt.',                   0,      4.6, NULL, 'OPERATIONAL', 'qd-0004', @today - INTERVAL 2 DAY),
  (6,  'seed-place-cho-dem-da-lat','GOOGLE',   'Chợ đêm Đà Lạt',         'Nguyễn Thị Minh Khai, Đà Lạt',      'Lâm Đồng', 'MARKET',     11.9430000, 108.4370000, NULL,                                                  NULL,   4.2, '{"periods":[{"open":{"day":0,"hour":17,"minute":0},"close":{"day":0,"hour":23,"minute":0}}]}', 'OPERATIONAL', NULL, @today - INTERVAL 2 DAY),
  (7,  'seed-place-cau-dat',       'PLACE_DB', 'Đồi chè Cầu Đất',        'Xuân Trường, Đà Lạt',               'Lâm Đồng', 'ATTRACTION', 11.8460000, 108.5560000, 'Đồi chè và điểm săn mây buổi sáng.',                    50000,  4.7, NULL, 'OPERATIONAL', 'qd-0005', @today - INTERVAL 2 DAY),
  (8,  'seed-place-tui-mo-to',     'GOOGLE',   'Tiệm cà phê Túi Mơ To',  'Hẻm 31 Sào Nam, Đà Lạt',            'Lâm Đồng', 'CAFE',       11.9550000, 108.4580000, NULL,                                                  NULL,   4.5, '{"periods":[{"open":{"day":0,"hour":7,"minute":0},"close":{"day":0,"hour":22,"minute":0}}]}', 'OPERATIONAL', NULL, @today - INTERVAL 2 DAY),
  (9,  'seed-place-tlung-tinh-yeu','PLACE_DB', 'Thung lũng Tình Yêu',    'Phường 8, Đà Lạt',                  'Lâm Đồng', 'ATTRACTION', 11.9780000, 108.4490000, 'Khu du lịch với hồ và đồi thông.',                      250000, 4.1, NULL, 'OPERATIONAL', 'qd-0006', @today - INTERVAL 2 DAY),
  (10, 'seed-place-quan-ba',       'PLACE_DB', 'Cổng trời Quản Bạ',      'Quản Bạ, Hà Giang',                 'Hà Giang', 'ATTRACTION', 23.0700000, 104.9900000, 'Điểm ngắm núi đôi Cô Tiên.',                            0,      4.6, NULL, 'OPERATIONAL', 'qd-0007', @today - INTERVAL 5 DAY),
  (11, 'seed-place-ma-pi-leng',    'PLACE_DB', 'Đèo Mã Pì Lèng',         'Mèo Vạc, Hà Giang',                 'Hà Giang', 'ATTRACTION', 23.2400000, 105.4100000, 'Một trong tứ đại đỉnh đèo, nhìn xuống sông Nho Quế.',   0,      4.9, NULL, 'OPERATIONAL', 'qd-0008', @today - INTERVAL 5 DAY),
  (12, 'seed-place-nha-vuong',     'PLACE_DB', 'Dinh thự họ Vương',      'Sà Phìn, Đồng Văn',                 'Hà Giang', 'MUSEUM',     23.2080000, 105.2400000, 'Dinh thự cổ của vua Mèo.',                              20000,  4.4, NULL, 'OPERATIONAL', 'qd-0009', @today - INTERVAL 5 DAY);

-- ---------------------------------------------------------------------
-- itinerary
--   1 Đà Nẵng – Hội An   COMPLETED (left the public list, JOB-04)   owner An
--   2 Đà Lạt             ONGOING                                     owner Bình
--   3 Hà Giang           UPCOMING, published                         owner An
--   4 Phú Quốc           DRAFT itinerary, only its owner (rule 4)    owner Chi
-- ---------------------------------------------------------------------

INSERT INTO trips (id, owner_id, title, description, destination, start_date, end_date, budget, party_size, interests, travel_style, status, is_published, published_at, feasibility_checked_at, feasibility_warnings) VALUES
  (1, 2, 'Đà Nẵng – Hội An 4 ngày', 'Biển, Bà Nà và phố cổ cho nhóm bạn.', 'Đà Nẵng', @today - INTERVAL 40 DAY, @today - INTERVAL 37 DAY, 20000000, 4, '["Biển","Ẩm thực"]',    'BALANCED',    'COMPLETED', FALSE, @today - INTERVAL 60 DAY, @today - INTERVAL 45 DAY, '[]'),
  (2, 3, 'Đà Lạt mộng mơ',          NULL,                                   'Đà Lạt',  @today - INTERVAL 1 DAY,  @today + INTERVAL 2 DAY,  9000000,  3, '["Cà phê","Chụp ảnh"]', 'RELAXED',     'ONGOING',   FALSE, NULL, @today - INTERVAL 2 DAY,
     '[{"level":"WARNING","rule":"TRAVEL_TIME","activityId":10,"message":"Từ trung tâm tới Cầu Đất mất khoảng 50 phút, nên đi trước 04:45."}]'),
  (3, 2, 'Phượt Hà Giang mùa hoa',  'Chạy xe máy cung đường Hà Giang – Đồng Văn – Mã Pì Lèng, tìm thêm 2 bạn có kinh nghiệm đi đèo.',
                                                                            'Hà Giang', @today + INTERVAL 20 DAY, @today + INTERVAL 23 DAY, 12000000, 5, '["Leo núi","Chụp ảnh"]','ADVENTUROUS', 'UPCOMING',  TRUE,  @today - INTERVAL 5 DAY, @today - INTERVAL 6 DAY, '[]'),
  (4, 4, 'Phú Quốc nghỉ dưỡng',     NULL,                                   'Phú Quốc', @today + INTERVAL 45 DAY, @today + INTERVAL 49 DAY, 25000000, 2, '["Biển","Lặn biển"]',  'RELAXED',     'DRAFT',     FALSE, NULL, NULL, NULL);

INSERT INTO itinerary_days (id, trip_id, day_number, date, note) VALUES
  (1, 1, 1, @today - INTERVAL 40 DAY, 'Đến Đà Nẵng, tắm biển'),
  (2, 1, 2, @today - INTERVAL 39 DAY, 'Bà Nà Hills'),
  (3, 1, 3, @today - INTERVAL 38 DAY, 'Hội An'),
  (4, 1, 4, @today - INTERVAL 37 DAY, 'Về'),
  (5, 2, 1, @today - INTERVAL 1 DAY,  NULL),
  (6, 2, 2, @today,                   NULL),
  (7, 2, 3, @today + INTERVAL 1 DAY,  NULL),
  (8, 2, 4, @today + INTERVAL 2 DAY,  'Ra sân bay lúc 15:00'),
  (9, 3, 1, @today + INTERVAL 20 DAY, 'Hà Nội – Hà Giang xe giường nằm'),
  (10,3, 2, @today + INTERVAL 21 DAY, 'Quản Bạ – Yên Minh'),
  (11,3, 3, @today + INTERVAL 22 DAY, 'Đồng Văn – Mã Pì Lèng'),
  (12,3, 4, @today + INTERVAL 23 DAY, 'Về Hà Nội');

-- PLACE activities hold places.google_place_id; flights and buses are CUSTOM stops with a transports row (UC037)
INSERT INTO activities (id, day_id, sequence, activity_type, place_id, place_name, address, latitude, longitude, start_time, end_time, estimated_cost, details, reason) VALUES
  (1,  1, 1, 'CUSTOM', NULL,                        'Sân bay Đà Nẵng', 'Sân bay Đà Nẵng', 16.0544000, 108.2022000, '07:00', '08:20', 1500000, NULL, NULL),
  (2,  1, 2, 'PLACE',  'seed-place-my-khe',         'Bãi biển Mỹ Khê', 'Phước Mỹ, Sơn Trà, Đà Nẵng', 16.0600000, 108.2470000, '15:00', '18:00', 0, NULL, 'Bãi biển đẹp nhất Đà Nẵng'),
  (3,  1, 3, 'PLACE',  'seed-place-cho-con',        'Chợ Cồn', '290 Hùng Vương, Hải Châu, Đà Nẵng', 16.0680000, 108.2140000, '19:00', '21:00', 200000, NULL, 'Ăn vặt địa phương'),
  (4,  2, 1, 'PLACE',  'seed-place-ba-na',          'Sun World Bà Nà Hills', 'Hòa Vang, Đà Nẵng', 15.9977000, 107.9880000, '08:00', '17:00', 900000, NULL, 'Cầu Vàng nổi tiếng'),
  (5,  3, 1, 'PLACE',  'seed-place-pho-co-hoi-an',  'Phố cổ Hội An', 'Minh An, Hội An, Quảng Nam', 15.8770000, 108.3280000, '09:00', '21:00', 120000, NULL, 'Di sản văn hóa thế giới'),
  (6,  3, 2, 'CUSTOM', NULL,                        'Lớp học nấu ăn Hội An', 'Thôn Trà Quế', NULL, NULL, '14:00', '17:00', 500000, NULL, NULL),
  (7,  4, 1, 'CUSTOM', NULL,                        'Sân bay Nội Bài', 'Sóc Sơn, Hà Nội', 21.2187000, 105.8042000, '18:00', '19:20', 1500000, NULL, NULL),
  (8,  5, 1, 'PLACE',  'seed-place-ho-xuan-huong',  'Hồ Xuân Hương', 'Phường 1, Đà Lạt', 11.9420000, 108.4410000, '15:00', '17:00', 0, NULL, NULL),
  (9,  5, 2, 'PLACE',  'seed-place-cho-dem-da-lat', 'Chợ đêm Đà Lạt', 'Nguyễn Thị Minh Khai, Đà Lạt', 11.9430000, 108.4370000, '19:00', '21:00', 150000, NULL, NULL),
  (10, 6, 1, 'PLACE',  'seed-place-cau-dat',        'Đồi chè Cầu Đất', 'Xuân Trường, Đà Lạt', 11.8460000, 108.5560000, '05:30', '09:00', 50000, NULL, 'Săn mây buổi sáng'),
  (11, 6, 2, 'PLACE',  'seed-place-tui-mo-to',      'Tiệm cà phê Túi Mơ To', 'Hẻm 31 Sào Nam, Đà Lạt', 11.9550000, 108.4580000, '14:00', '16:00', 100000, NULL, NULL),
  (12, 7, 1, 'PLACE',  'seed-place-tlung-tinh-yeu', 'Thung lũng Tình Yêu', 'Phường 8, Đà Lạt', 11.9780000, 108.4490000, '08:00', '11:00', 250000, NULL, NULL),
  (13, 9, 1, 'CUSTOM', NULL,                        'Bến xe Mỹ Đình', 'Bến xe Mỹ Đình, Hà Nội', 21.0280000, 105.7780000, '21:00', NULL, 350000, NULL, NULL),
  (14, 10,1, 'PLACE',  'seed-place-quan-ba',        'Cổng trời Quản Bạ', 'Quản Bạ, Hà Giang', 23.0700000, 104.9900000, '09:00', '10:30', 0, NULL, NULL),
  (15, 11,1, 'PLACE',  'seed-place-ma-pi-leng',     'Đèo Mã Pì Lèng', 'Mèo Vạc, Hà Giang', 23.2400000, 105.4100000, '08:00', '12:00', 0, NULL, 'Một trong tứ đại đỉnh đèo'),
  (16, 11,2, 'PLACE',  'seed-place-nha-vuong',      'Dinh thự họ Vương', 'Sà Phìn, Đồng Văn', 23.2080000, 105.2400000, '14:00', '16:00', 20000, NULL, NULL);

INSERT INTO transports (activity_id, vehicle_type, departure_time, arrival_time, note, created_by) VALUES
  (1,  'PLANE', TIMESTAMP(@today - INTERVAL 40 DAY, '07:00:00'), TIMESTAMP(@today - INTERVAL 40 DAY, '08:20:00'), 'Chuyến bay HAN – DAD, VN123', 2),
  (7,  'PLANE', TIMESTAMP(@today - INTERVAL 37 DAY, '18:00:00'), TIMESTAMP(@today - INTERVAL 37 DAY, '19:20:00'), 'Chuyến bay DAD – HAN, VN128', 2),
  (13, 'COACH', TIMESTAMP(@today + INTERVAL 20 DAY, '21:00:00'), TIMESTAMP(@today + INTERVAL 21 DAY, '04:00:00'), 'Xe giường nằm nhà xe Bằng Phấn', 2);

INSERT INTO budget_items (trip_id, category, planned_amount) VALUES
  (1, 'FOOD', 5000000), (1, 'TRANSPORT', 7000000), (1, 'ACCOMMODATION', 6000000), (1, 'TICKET', 2000000),
  (2, 'FOOD', 3000000), (2, 'TRANSPORT', 3000000), (2, 'ACCOMMODATION', 3000000),
  (3, 'FOOD', 3000000), (3, 'TRANSPORT', 6000000), (3, 'ACCOMMODATION', 3000000);

-- GBR-01: score = 100 - 15 x errors - 5 x warnings; the latest row is copied to trips.feasibility_*
INSERT INTO feasibility_checks (trip_id, trigger_type, score, error_count, warning_count, issues, fix_suggestions, checked_with_maps, checked_by, created_at) VALUES
  (1, 'AI_GENERATE', 100, 0, 0, '[]', NULL, TRUE, 2, @today - INTERVAL 45 DAY),
  (2, 'MANUAL_EDIT',  85, 1, 0,
     '[{"level":"ERROR","rule":"OVERLAP","activityId":11,"message":"Tiệm cà phê trùng giờ với hoạt động khác."}]',
     '[{"activityId":11,"suggestion":"Dời sang 14:00 – 16:00"}]', TRUE, 3, @today - INTERVAL 3 DAY),
  (2, 'APPLY_FIX',    95, 0, 1,
     '[{"level":"WARNING","rule":"TRAVEL_TIME","activityId":10,"message":"Từ trung tâm tới Cầu Đất mất khoảng 50 phút, nên đi trước 04:45."}]',
     NULL, TRUE, 3, @today - INTERVAL 2 DAY),
  (3, 'AI_GENERATE', 100, 0, 0, '[]', NULL, TRUE, 2, @today - INTERVAL 6 DAY);

-- ---------------------------------------------------------------------
-- member (every trip has its ACTIVE OWNER row – rule 1; roles are OWNER or MEMBER – GBR-02)
-- ---------------------------------------------------------------------

INSERT INTO trip_members (id, trip_id, user_id, role, status, joined_at, left_at) VALUES
  (1,  1, 2, 'OWNER',  'ACTIVE', @today - INTERVAL 60 DAY, NULL),
  (2,  1, 3, 'MEMBER', 'ACTIVE', @today - INTERVAL 58 DAY, NULL),
  (3,  1, 5, 'MEMBER', 'ACTIVE', @today - INTERVAL 55 DAY, NULL),
  (4,  1, 6, 'MEMBER', 'ACTIVE', @today - INTERVAL 50 DAY, NULL),
  (5,  2, 3, 'OWNER',  'ACTIVE', @today - INTERVAL 30 DAY, NULL),
  (6,  2, 2, 'MEMBER', 'ACTIVE', @today - INTERVAL 28 DAY, NULL),
  (7,  2, 7, 'MEMBER', 'ACTIVE', @today - INTERVAL 20 DAY, NULL),
  (8,  3, 2, 'OWNER',  'ACTIVE', @today - INTERVAL 10 DAY, NULL),
  (9,  3, 4, 'MEMBER', 'ACTIVE', @today - INTERVAL 8 DAY,  NULL),
  (10, 3, 8, 'MEMBER', 'ACTIVE', @today - INTERVAL 3 DAY,  NULL),
  (11, 3, 5, 'MEMBER', 'LEFT',   @today - INTERVAL 9 DAY,  @today - INTERVAL 4 DAY),
  (12, 4, 4, 'OWNER',  'ACTIVE', @today - INTERVAL 7 DAY,  NULL);

INSERT INTO invitations (id, trip_id, inviter_id, type, invitee_id, invitee_email, message, token_hash, status, expires_at, responded_at, created_at) VALUES
  (1, 3, 2, 'USER',  3,    NULL,                 'Đi Hà Giang với nhóm mình nhé!', NULL,                       'PENDING',   @today + INTERVAL 5 DAY,  NULL,                     @today - INTERVAL 2 DAY),
  (2, 3, 2, 'EMAIL', NULL, 'banmoi@example.com', NULL,                             SHA2('seed-invite-2', 256), 'PENDING',   @today + INTERVAL 6 DAY,  NULL,                     @today - INTERVAL 1 DAY),
  (3, 2, 3, 'USER',  6,    NULL,                 NULL,                             NULL,                       'DECLINED',  @today - INTERVAL 15 DAY, @today - INTERVAL 20 DAY, @today - INTERVAL 22 DAY),
  (4, 4, 4, 'LINK',  NULL, NULL,                 NULL,                             SHA2('seed-invite-4', 256), 'PENDING',   @today + INTERVAL 7 DAY,  NULL,                     NOW()),
  (5, 3, 2, 'USER',  7,    NULL,                 NULL,                             NULL,                       'CANCELLED', @today + INTERVAL 1 DAY,  NULL,                     @today - INTERVAL 6 DAY);

-- open_slots of Hà Giang: party of 5 – 3 ACTIVE members = 2
INSERT INTO trip_criteria (trip_id, min_age, max_age, gender, min_budget, max_budget, interests, travel_style, open_slots) VALUES
  (1, 20, 35, 'ANY', 4000000, 6000000, '["Biển","Ẩm thực"]',    'BALANCED',    0),
  (3, 20, 40, 'ANY', 2000000, 4000000, '["Leo núi","Chụp ảnh"]', 'ADVENTUROUS', 2);

-- Group review of the Đà Lạt itinerary (GBR-22): confirmed by both members
INSERT INTO itinerary_reviews (id, trip_id, version, submitted_by, status, deadline_at, closed_at, created_at) VALUES
  (1, 2, 1, 3, 'CONFIRMED', @today - INTERVAL 5 DAY + INTERVAL 48 HOUR, @today - INTERVAL 4 DAY, @today - INTERVAL 5 DAY);

INSERT INTO review_votes (review_id, voter_id, decision, reason) VALUES
  (1, 2, 'APPROVE', NULL),
  (1, 7, 'APPROVE', NULL);

-- ---------------------------------------------------------------------
-- discovery (REQUEST = sent by the traveler; SUGGESTION = a member suggests someone, UC064)
-- ---------------------------------------------------------------------

INSERT INTO join_requests (trip_id, user_id, type, suggested_by, message, match_score, status, responded_at, created_at) VALUES
  (3, 6, 'REQUEST',    NULL, 'Mình rất muốn đi Hà Giang cùng nhóm!', 82.50, 'PENDING',  NULL, NOW() - INTERVAL 10 HOUR),
  (3, 7, 'REQUEST',    NULL, 'Cho mình tham gia với nhé.',            64.00, 'PENDING',  NULL, NOW() - INTERVAL 30 HOUR),
  (3, 8, 'REQUEST',    NULL, 'Mình có kinh nghiệm chạy xe máy đèo.',  90.00, 'APPROVED', @today - INTERVAL 3 DAY, @today - INTERVAL 4 DAY),
  (1, 7, 'REQUEST',    NULL, 'Còn chỗ không bạn?',                    70.00, 'EXPIRED',  NULL, @today - INTERVAL 55 DAY),
  (3, 5, 'SUGGESTION', 8,    'Anh Dũng rành lịch sử vùng cao, đi cùng sẽ vui.', NULL, 'PENDING', NULL, NOW() - INTERVAL 5 HOUR);

-- Favourites are published trips only (DR-36)
INSERT INTO favorite_trips (user_id, trip_id) VALUES
  (6, 3), (7, 3), (3, 3);

-- ---------------------------------------------------------------------
-- community (every photo belongs to the album of its trip – UC088)
-- ---------------------------------------------------------------------

INSERT INTO posts (id, trip_id, author_id, content, status, created_at) VALUES
  (1, 1, 2, 'Hoàng hôn ở Mỹ Khê đẹp không tả nổi 🌅', 'VISIBLE', @today - INTERVAL 40 DAY + INTERVAL 18 HOUR),
  (2, 1, 3, 'Cao lầu Hội An ngon nhất từng ăn!',      'VISIBLE', @today - INTERVAL 38 DAY + INTERVAL 13 HOUR),
  (3, 2, 7, 'Săn mây Cầu Đất thành công ☁️',           'VISIBLE', @today + INTERVAL 7 HOUR),
  (4, 1, 6, 'Bán tour giá rẻ, inbox ngay!!!',         'HIDDEN',  @today - INTERVAL 37 DAY);

INSERT INTO photos (trip_id, uploaded_by, post_id, file_path, caption) VALUES
  (1, 2, 1,    'uploads/posts/sample-my-khe.jpg',  'Hoàng hôn Mỹ Khê'),
  (2, 7, 3,    'uploads/posts/sample-cau-dat.jpg', 'Biển mây Cầu Đất'),
  (1, 3, NULL, 'uploads/posts/sample-hoi-an.jpg',  'Phố cổ về đêm');

INSERT INTO comments (post_id, author_id, content, status) VALUES
  (1, 3, 'Ảnh đẹp quá anh ơi!', 'VISIBLE'),
  (1, 5, 'Lần sau đi tiếp nhé.', 'VISIBLE'),
  (2, 2, 'Chuẩn luôn!',          'VISIBLE'),
  (3, 2, 'Sáng nay lạnh ghê.',   'VISIBLE');

INSERT INTO messages (trip_id, sender_id, content, created_at) VALUES
  (2, 3, 'Mọi người nhớ dậy lúc 4h45 nhé!',   @today - INTERVAL 1 DAY + INTERVAL 21 HOUR),
  (2, 2, 'Ok, mình đặt báo thức rồi.',        @today - INTERVAL 1 DAY + INTERVAL 21 HOUR + INTERVAL 5 MINUTE),
  (2, 7, 'Có ai mang áo mưa không?',          @today + INTERVAL 6 HOUR),
  (3, 2, 'Chào cả nhóm, chuyến đi còn 20 ngày nữa!', @today - INTERVAL 2 DAY),
  (3, 4, 'Mình sẽ lo phần thuê xe máy.',      @today - INTERVAL 2 DAY + INTERVAL 1 HOUR);

-- ---------------------------------------------------------------------
-- groupplan
-- ---------------------------------------------------------------------

INSERT INTO activity_suggestions (trip_id, suggested_by, place_id, activity_name, description, status, accepted_activity_id, responded_at) VALUES
  (2, 7, NULL,                    'Đi xe đạp quanh hồ Tuyền Lâm', 'Thuê xe đạp đôi, khoảng 2 tiếng', 'PENDING',  NULL, NULL),
  (3, 4, 'seed-place-ma-pi-leng', 'Chèo thuyền sông Nho Quế',     'Đi thuyền dưới chân Mã Pì Lèng',  'ACCEPTED', 15,   @today - INTERVAL 5 DAY);

INSERT INTO polls (id, trip_id, creator_id, question, status, closed_at) VALUES
  (1, 2, 3, 'Tối nay ăn gì?',             'OPEN',   NULL),
  (2, 3, 2, 'Thuê xe máy hay đi xe khách?', 'CLOSED', @today - INTERVAL 1 DAY);

INSERT INTO poll_options (id, poll_id, option_text, display_order) VALUES
  (1, 1, 'Lẩu gà lá é', 1),
  (2, 1, 'Bánh căn',    2),
  (3, 1, 'Nướng ngói',  3),
  (4, 2, 'Thuê xe máy', 1),
  (5, 2, 'Xe khách',    2);

INSERT INTO poll_votes (poll_id, poll_option_id, user_id) VALUES
  (1, 1, 3), (1, 1, 7), (1, 2, 2),
  (2, 4, 2), (2, 4, 4), (2, 5, 8);

INSERT INTO checklist_items (trip_id, created_by, assigned_to, item_name, is_completed) VALUES
  (2, 3, 3,    'Đặt homestay',        TRUE),
  (2, 3, 2,    'Thuê xe máy',         TRUE),
  (2, 2, 7,    'Mang áo ấm',          FALSE),
  (3, 2, 4,    'Thuê 3 xe máy',       FALSE),
  (3, 2, NULL, 'Mua thuốc say xe',    FALSE),
  (3, 4, 8,    'Kiểm tra thời tiết',  FALSE);

INSERT INTO group_notes (trip_id, created_by, title, content) VALUES
  (2, 3, 'Thông tin homestay', 'Homestay Hoa Đà Lạt – 12 Trần Hưng Đạo. Wi-Fi: hoadalat / 12345678. Check-in 14:00, check-out 12:00.'),
  (3, 2, 'Lưu ý khi chạy đèo', 'Luôn đi thành đoàn, không vượt ở khúc cua, kiểm tra phanh trước khi xuất phát.');

-- ---------------------------------------------------------------------
-- place (live location only for the ONGOING trip – rule 9)
-- ---------------------------------------------------------------------

INSERT INTO location_shares (trip_id, user_id, latitude, longitude, is_active) VALUES
  (2, 3, 11.9404000, 108.4583000, TRUE),
  (2, 2, 11.9420000, 108.4410000, TRUE),
  (2, 7, 11.9550000, 108.4580000, FALSE);

-- ---------------------------------------------------------------------
-- expense (shares add up to the amount – DR-22; EQUAL remainder goes to the payer – DR-23)
--   balance = paid - shares + confirmed settlements sent - confirmed settlements received
--   Đà Nẵng: Em still owes An 1.500.000, Bình 900.000, Dũng 400.000 (everybody else settled).
--   Đà Lạt:  Giang marked 900.000 as sent to Bình, waiting for Bình to confirm.
-- created_at = the day of the expense, so the Đà Nẵng expenses are locked by the later settlements.
-- ---------------------------------------------------------------------

INSERT INTO expenses (id, trip_id, payer_id, description, amount, category, split_type, expense_date, created_by, created_at) VALUES
  (1, 1, 2, 'Khách sạn 3 đêm',     6000000, 'ACCOMMODATION', 'EQUAL',  @today - INTERVAL 40 DAY, 2, @today - INTERVAL 40 DAY + INTERVAL 20 HOUR),
  (2, 1, 3, 'Vé Bà Nà Hills',      3600000, 'TICKET',        'EQUAL',  @today - INTERVAL 39 DAY, 2, @today - INTERVAL 39 DAY + INTERVAL 20 HOUR),
  (3, 1, 5, 'Hải sản tối ngày 3',  2000000, 'FOOD',          'CUSTOM', @today - INTERVAL 38 DAY, 2, @today - INTERVAL 38 DAY + INTERVAL 22 HOUR),
  (4, 2, 3, 'Homestay 3 đêm',      2700000, 'ACCOMMODATION', 'EQUAL',  @today - INTERVAL 1 DAY,  3, @today - INTERVAL 1 DAY + INTERVAL 15 HOUR),
  (5, 2, 2, 'Thuê xe máy',          600000, 'TRANSPORT',     'EQUAL',  @today,                   3, @today + INTERVAL 8 HOUR);

INSERT INTO expense_shares (expense_id, user_id, share_amount) VALUES
  (1, 2, 1500000), (1, 3, 1500000), (1, 5, 1500000), (1, 6, 1500000),
  (2, 2,  900000), (2, 3,  900000), (2, 5,  900000), (2, 6,  900000),
  (3, 2,  600000), (3, 3,  400000), (3, 5,  600000), (3, 6,  400000),
  (4, 3,  900000), (4, 2,  900000), (4, 7,  900000),
  (5, 2,  200000), (5, 3,  200000), (5, 7,  200000);

INSERT INTO settlements (trip_id, debtor_id, creditor_id, amount, status, sent_at, confirmed_at, created_at) VALUES
  (1, 3, 2, 1500000, 'CONFIRMED', @today - INTERVAL 35 DAY, @today - INTERVAL 35 DAY + INTERVAL 2 HOUR, @today - INTERVAL 35 DAY),
  (1, 5, 2, 1500000, 'CONFIRMED', @today - INTERVAL 34 DAY, @today - INTERVAL 34 DAY + INTERVAL 1 HOUR, @today - INTERVAL 34 DAY),
  (1, 2, 3,  900000, 'CONFIRMED', @today - INTERVAL 35 DAY, @today - INTERVAL 35 DAY + INTERVAL 3 HOUR, @today - INTERVAL 35 DAY),
  (1, 5, 3,  900000, 'CONFIRMED', @today - INTERVAL 34 DAY, @today - INTERVAL 34 DAY + INTERVAL 2 HOUR, @today - INTERVAL 34 DAY),
  (1, 2, 5,  600000, 'CONFIRMED', @today - INTERVAL 35 DAY, @today - INTERVAL 35 DAY + INTERVAL 4 HOUR, @today - INTERVAL 35 DAY),
  (1, 3, 5,  400000, 'CONFIRMED', @today - INTERVAL 35 DAY, @today - INTERVAL 35 DAY + INTERVAL 5 HOUR, @today - INTERVAL 35 DAY),
  (2, 7, 3,  900000, 'PENDING',   NOW() - INTERVAL 2 HOUR,  NULL,                                       NOW() - INTERVAL 2 HOUR);

-- ---------------------------------------------------------------------
-- history (ratings and recommended trips only for the COMPLETED trip – rule 8)
-- ---------------------------------------------------------------------

INSERT INTO companion_reviews (trip_id, reviewer_id, reviewee_id, rating, criteria_score, comment) VALUES
  (1, 3, 2, 5, 5,    'Trưởng nhóm chu đáo, lịch trình hợp lý.'),
  (1, 5, 2, 4, 4,    'Vui vẻ, nhiệt tình.'),
  (1, 6, 2, 5, 5,    NULL),
  (1, 2, 3, 5, NULL, 'Quản lý chi tiêu rất minh bạch.'),
  (1, 2, 5, 4, NULL, NULL),
  (1, 2, 6, 3, NULL, 'Hay đến trễ.'),
  (1, 3, 6, 3, NULL, NULL);

INSERT INTO recommended_trips (id, trip_id, shared_by, title, summary, status) VALUES
  (1, 1, 2, 'Đà Nẵng – Hội An 4 ngày 3 đêm cho nhóm bạn',
   'Lịch trình cân bằng giữa biển, Bà Nà và phố cổ, chi phí khoảng 5 triệu/người.', 'VISIBLE');

-- ---------------------------------------------------------------------
-- notification
-- ---------------------------------------------------------------------

INSERT INTO notifications (user_id, type, title, content, link, is_read, created_at) VALUES
  (2, 'JOIN_REQUEST', 'Yêu cầu tham gia mới', 'Võ Thị Em muốn tham gia chuyến "Phượt Hà Giang mùa hoa".',   '/trips/3/join-requests',  FALSE, NOW() - INTERVAL 10 HOUR),
  (2, 'JOIN_REQUEST', 'Đề xuất thành viên',  'Đặng Văn Hải đề xuất mời Phạm Quốc Dũng vào chuyến Hà Giang.', '/trips/3/join-requests',  FALSE, NOW() - INTERVAL 5 HOUR),
  (3, 'SETTLEMENT',   'Xác nhận thanh toán', 'Hoàng Thu Giang báo đã chuyển bạn 900.000đ (Đà Lạt mộng mơ).', '/trips/2/group/expenses', FALSE, NOW() - INTERVAL 2 HOUR),
  (3, 'INVITATION',   'Lời mời',             'Nguyễn Văn An mời bạn tham gia "Phượt Hà Giang mùa hoa".',     '/discover/3',             FALSE, NOW() - INTERVAL 2 DAY),
  (3, 'MESSAGE',      NULL,                  'Hoàng Thu Giang: Có ai mang áo mưa không?',                    '/trips/2/group/chat',     TRUE,  NOW() - INTERVAL 1 HOUR),
  (6, 'EXPENSE',      'Còn khoản chưa trả',  'Bạn còn nợ 2.800.000đ trong chuyến Đà Nẵng – Hội An.',          '/trips/1/group/expenses', FALSE, NOW() - INTERVAL 5 DAY),
  (5, 'VERIFICATION', 'Xác minh tài khoản',  'Yêu cầu xác minh tài khoản của bạn bị từ chối.',               '/profile',                TRUE,  @today - INTERVAL 20 DAY),
  (5, 'AD_PAYMENT',   'Thanh toán quảng cáo','Thanh toán kỳ 1 của banner "Homestay Phố Núi" đã được duyệt.', '/partner/statements',     TRUE,  @today - INTERVAL 5 DAY);

-- ---------------------------------------------------------------------
-- admin (report_categories 1–6 are created by vietmate.sql)
-- ---------------------------------------------------------------------

INSERT INTO violation_reports (reporter_id, report_category_id, target_type, target_id, description, status, handled_by, action, handling_note, handled_at) VALUES
  (2, 1, 'POST',    4,  'Bài đăng quảng cáo tour trong nhóm.',      'RESOLVED',  1,    'HIDE_CONTENT', 'Quảng cáo không liên quan tới chuyến đi.', @today - INTERVAL 36 DAY),
  (3, 3, 'PROFILE', 10, 'Người dùng nhắn tin xúc phạm.',            'RESOLVED',  1,    'LOCK_ACCOUNT', 'Nhắn tin xúc phạm thành viên khác.',       @today - INTERVAL 30 DAY),
  (7, 5, 'TRIP',    3,  'Thông tin chi phí có vẻ không chính xác.', 'DISMISSED', 1,    'NONE',         'Chi phí hợp lý, không vi phạm.',           @today - INTERVAL 2 DAY),
  (8, 2, 'MESSAGE', 3,  'Nghi ngờ lừa đảo.',                        'PENDING',   NULL, NULL,           NULL,                                       NULL),
  (6, 6, 'COMMENT', 2,  NULL,                                       'PENDING',   NULL, NULL,           NULL,                                       NULL);

-- ---------------------------------------------------------------------
-- advertising (ad_prices 1 = LEFT, 2 = RIGHT are created by vietmate.sql)
--   Dũng's homestay: banner 1 RUNNING on the left since 40 days (cycle 1 paid, cycle 2 open),
--   banner 2 waiting for the Admin on the right.
-- ---------------------------------------------------------------------

INSERT INTO partners (id, user_id, business_name, business_type, address, phone_number, contact_email, status) VALUES
  (1, 5, 'Homestay Phố Núi', 'HOTEL', '15 Lê Hồng Phong, Đà Lạt', '0987654321', 'phonui.homestay@gmail.com', 'ACTIVE');

INSERT INTO ad_banners (id, partner_id, placement, title, image_path, target_url, cpc_cap_per_cycle, fixed_fee, cpc_price, status, terms_accepted_at, reviewed_by, reviewed_at, approved_at) VALUES
  (1, 1, 'LEFT',  'Homestay Phố Núi – giảm 15% cho nhóm', 'uploads/banners/seed-phonui-left.jpg',  'https://phonui.example.com', 200000, 300000, 2000, 'RUNNING', @today - INTERVAL 41 DAY, 1, @today - INTERVAL 40 DAY, @today - INTERVAL 40 DAY),
  (2, 1, 'RIGHT', 'Tour săn mây Đà Lạt',                  'uploads/banners/seed-phonui-right.jpg', 'https://phonui.example.com/tour', 100000, NULL, NULL, 'PENDING', NOW() - INTERVAL 1 DAY, NULL, NULL, NULL);

-- total_amount = fixed_fee + cpc_amount (chk_ad_statements_amounts)
INSERT INTO ad_statements (id, banner_id, cycle_no, cycle_start, cycle_end, fixed_fee, valid_clicks, cpc_amount, total_amount, cap_reached_at, due_at, status, paid_at) VALUES
  (1, 1, 1, @today - INTERVAL 40 DAY, @today - INTERVAL 10 DAY, 300000, 45, 90000, 390000, NULL, @today - INTERVAL 3 DAY, 'PAID', @today - INTERVAL 5 DAY),
  (2, 1, 2, @today - INTERVAL 10 DAY, @today + INTERVAL 20 DAY, 300000, 12, 24000, 324000, NULL, NULL,                    'OPEN', NULL);

INSERT INTO ad_payments (statement_id, amount, bank_reference, transferred_at, receipt_image_path, status, reviewed_by, reviewed_at) VALUES
  (1, 390000, 'VCB-SEED-0001', @today - INTERVAL 7 DAY, 'uploads/ad-payments/seed-0001.jpg', 'APPROVED', 1, @today - INTERVAL 5 DAY);

INSERT INTO ad_clicks (banner_id, statement_id, session_hash, clicked_at, is_valid, invalid_reason) VALUES
  (1, 2, SHA2('seed-session-1', 256), NOW() - INTERVAL 3 HOUR,  TRUE,  NULL),
  (1, 2, SHA2('seed-session-1', 256), NOW() - INTERVAL 170 MINUTE, FALSE, 'DUPLICATE'),
  (1, 2, SHA2('seed-session-2', 256), NOW() - INTERVAL 1 HOUR,  TRUE,  NULL),
  (1, 2, SHA2('seed-session-3', 256), NOW() - INTERVAL 30 MINUTE, FALSE, 'OWN_CLICK');

INSERT INTO ad_daily_stats (banner_id, stat_date, impressions, clicks, valid_clicks) VALUES
  (1, @today - INTERVAL 2 DAY, 310, 6, 5),
  (1, @today - INTERVAL 1 DAY, 284, 5, 5),
  (1, @today,                  120, 4, 2);
