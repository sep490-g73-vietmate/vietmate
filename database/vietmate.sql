-- =====================================================================
-- VietMate – full database script (MySQL 8.0.16+)
-- HOW TO USE: open this file in MySQL Workbench and run it all
-- (Ctrl + Shift + Enter). It creates the database `vietmate` if needed,
-- DROPS all VietMate tables and creates them again with the reference
-- data. Re-run it whenever the script changes – existing data is lost,
-- so use it on development databases only.
--
-- Source: SRS (Report 3) I.3 conceptual ERD (30 entities), 3.2 entity
--         descriptions, 3.3 DR-01 – DR-55, V.1 GBR-01 – GBR-23, BR-26 – BR-33, the 154
--         use cases UC001 – UC154 (FE-01 – FE-09); advertising rules from the
--         campaign analysis agreed on 19/11/2026; SDD (Report 4) I.3 conventions.
-- Conventions: tables snake_case plural; PK `id`; FK `<table>_id`;
-- status / type columns VARCHAR(20) + CHECK; money DECIMAL(12,0) VND;
-- every table has created_at / updated_at; uk_ / idx_ / fk_ names.
-- Rules that a database cannot enforce are listed at the end.
--
-- ERD entity -> table(s)
--   USER               users, travel_profiles, user_settings, auth_tokens
--   NOTIFICATION       notifications
--   ID VERIFICATION    id_verifications
--   VIOLATION REPORT   violation_reports          REPORT CATEGORY  report_categories
--   TRIP               trips, itinerary_days, budget_items (category budgets),
--                      trip_criteria (companion criteria, places available),
--                      favorite_trips, recommended_trips (Recommended)
--   FEASIBILITY CHECK  feasibility_checks         ACTIVITY         activities
--   PLACE              places                     TRANSPORT        transports
--   INVITATION         invitations                JOIN REQUEST     join_requests
--   TRIP MEMBER        trip_members, location_shares (live location)
--   ITINERARY REVIEW   itinerary_reviews (one per submission), review_votes (answers)
--   OWNER ELECTION     owner_elections, owner_election_votes
--   MEMBER RATING      companion_reviews (name kept: used by the JPA entity)
--   EXPENSE            expense_splits, expenses, expense_shares   SETTLEMENT       settlements
--   MESSAGE            messages                   POST             posts
--   COMMENT            comments                   PHOTO            photos
--   GROUP NOTE         group_notes                POLL             polls, poll_options, poll_votes
--   CHECKLIST ITEM     checklist_items            ACTIVITY SUGGESTION activity_suggestions
--   PARTNER            partners, ad_wallet_transactions   AD BANNER  ad_banners, ad_prices,
--                                                     ad_impressions, ad_clicks, ad_daily_stats
--   AD CAMPAIGN        ad_campaigns               AD TOP-UP        ad_topups (+ ad_click_disputes)
--   AI COIN WALLET     ai_wallets, ai_coin_transactions (UC160 – UC164, BR-36, BR-37)
--   AI FEEDBACK        ai_itinerary_ratings, ai_place_reviews (rewarded with AI coins)
-- =====================================================================

SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS vietmate CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE vietmate;

-- ---------------------------------------------------------------------
-- Drop old tables (any order: foreign key checks are off). Add new tables here too.
-- The names in the second block are no longer created; they stay in this list only
-- so that databases built from older versions of the script are cleaned.
-- ---------------------------------------------------------------------
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS users;
DROP TABLE IF EXISTS travel_profiles;
DROP TABLE IF EXISTS auth_tokens;
DROP TABLE IF EXISTS user_settings;
DROP TABLE IF EXISTS id_verifications;
DROP TABLE IF EXISTS trips;
DROP TABLE IF EXISTS itinerary_days;
DROP TABLE IF EXISTS places;
DROP TABLE IF EXISTS activities;
DROP TABLE IF EXISTS budget_items;
DROP TABLE IF EXISTS transports;
DROP TABLE IF EXISTS feasibility_checks;
DROP TABLE IF EXISTS ai_place_reviews;
DROP TABLE IF EXISTS ai_itinerary_ratings;
DROP TABLE IF EXISTS ai_coin_transactions;
DROP TABLE IF EXISTS ai_wallets;
DROP TABLE IF EXISTS trip_members;
DROP TABLE IF EXISTS invitations;
DROP TABLE IF EXISTS owner_elections;
DROP TABLE IF EXISTS owner_election_votes;
DROP TABLE IF EXISTS trip_criteria;
DROP TABLE IF EXISTS itinerary_reviews;
DROP TABLE IF EXISTS review_votes;
DROP TABLE IF EXISTS join_requests;
DROP TABLE IF EXISTS favorite_trips;
DROP TABLE IF EXISTS posts;
DROP TABLE IF EXISTS album_folders;
DROP TABLE IF EXISTS photos;
DROP TABLE IF EXISTS comments;
DROP TABLE IF EXISTS messages;
DROP TABLE IF EXISTS location_shares;
DROP TABLE IF EXISTS activity_suggestions;
DROP TABLE IF EXISTS polls;
DROP TABLE IF EXISTS poll_options;
DROP TABLE IF EXISTS poll_votes;
DROP TABLE IF EXISTS checklist_items;
DROP TABLE IF EXISTS group_notes;
DROP TABLE IF EXISTS expense_splits;
DROP TABLE IF EXISTS expenses;
DROP TABLE IF EXISTS expense_shares;
DROP TABLE IF EXISTS settlements;
DROP TABLE IF EXISTS companion_reviews;
DROP TABLE IF EXISTS recommended_trips;
DROP TABLE IF EXISTS notifications;
DROP TABLE IF EXISTS report_categories;
DROP TABLE IF EXISTS violation_reports;
DROP TABLE IF EXISTS partners;
DROP TABLE IF EXISTS ad_prices;
DROP TABLE IF EXISTS ad_banners;
DROP TABLE IF EXISTS ad_campaigns;
DROP TABLE IF EXISTS ad_topups;
DROP TABLE IF EXISTS ad_impressions;
DROP TABLE IF EXISTS ad_click_disputes;
DROP TABLE IF EXISTS ad_wallet_transactions;
DROP TABLE IF EXISTS ad_clicks;
DROP TABLE IF EXISTS ad_daily_stats;
-- old names
DROP TABLE IF EXISTS account_verifications;
DROP TABLE IF EXISTS owner_transfers;
DROP TABLE IF EXISTS owner_transfer_votes;
DROP TABLE IF EXISTS settlement_payments;
DROP TABLE IF EXISTS friendships;
DROP TABLE IF EXISTS booking_files;
DROP TABLE IF EXISTS invite_suggestions;
DROP TABLE IF EXISTS reminders;
DROP TABLE IF EXISTS recommended_feedbacks;
DROP TABLE IF EXISTS ad_statements;
DROP TABLE IF EXISTS ad_payments;
SET FOREIGN_KEY_CHECKS = 1;

-- Each module below has ONE owner: only that person edits its section.
-- Sections are ordered so that every foreign key points to an earlier table.

-- ---------------------------------------------------------------------
-- MODULE account – owner: Long
-- ---------------------------------------------------------------------

CREATE TABLE users (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  email              VARCHAR(100) NOT NULL,
  username           VARCHAR(50)  NOT NULL,
  full_name          VARCHAR(100) NOT NULL,
  phone_number       VARCHAR(20)  NULL COMMENT 'Shown on the profile as allowed by user_settings (UC011, UC014); not verified',
  password_hash      VARCHAR(60)  NOT NULL COMMENT 'BCrypt hash',
  avatar_url         VARCHAR(255) NULL,
  role               VARCHAR(20)  NOT NULL DEFAULT 'TRAVELER' COMMENT 'Trip Owner, Trip Member and Partner are roles inside trips / partners, not account roles',
  status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'DEACTIVATED by the user (UC016); LOCKED by the Admin (UC121, GBR-06)',
  deactivated_at     DATETIME     NULL COMMENT 'When the user deactivated the account; NULL again after reactivation (UC003)',
  lock_reason        VARCHAR(500) NULL COMMENT 'Reason given by the Admin (UC121); NULL after unlocking (UC122)',
  locked_at          DATETIME     NULL,
  email_verified     BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE after the email code is entered (UC002)',
  is_verified        BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'ID verified by the Admin (UC124); needed to publish a trip (GBR-17)',
  failed_login_count INT          NOT NULL DEFAULT 0,
  lock_until         DATETIME     NULL COMMENT 'Sign-in blocked until this time after 5 failed attempts (UC003)',
  last_login_at      DATETIME     NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_email (email),
  UNIQUE KEY uk_users_username (username),
  KEY idx_users_status (status),
  CONSTRAINT chk_users_role   CHECK (role IN ('TRAVELER', 'ADMIN')),
  CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'LOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE travel_profiles (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  user_id       BIGINT        NOT NULL,
  date_of_birth DATE          NULL COMMENT 'The age is computed from it (UC011); used by the match score (GBR-21)',
  age           TINYINT       NULL COMMENT 'Deprecated: kept until the profile pages use date_of_birth, then dropped',
  gender        VARCHAR(20)   NULL,
  special_needs VARCHAR(300)  NULL COMMENT 'e.g. travels with small children or elderly people; given to the AI (UC012, UC041)',
  interests     VARCHAR(500)  NULL COMMENT 'Comma-separated interest codes',
  budget_level  VARCHAR(20)   NULL COMMENT 'Shown on the profile (UC010, UC019)',
  budget        DECIMAL(12,0) NULL COMMENT 'Usual budget per person per trip, VND (UC012); used by the match score (GBR-21)',
  travel_style  VARCHAR(20)   NULL,
  bio           VARCHAR(500)  NULL,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_travel_profiles_user (user_id) COMMENT 'One set of travel preferences per user (DR-03)',
  CONSTRAINT fk_travel_profiles_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_travel_profiles_age    CHECK (age IS NULL OR age BETWEEN 1 AND 120),
  CONSTRAINT chk_travel_profiles_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER')),
  CONSTRAINT chk_travel_profiles_budget CHECK (budget_level IS NULL OR budget_level IN ('LOW', 'MEDIUM', 'HIGH')),
  CONSTRAINT chk_travel_profiles_amount CHECK (budget IS NULL OR budget >= 0),
  CONSTRAINT chk_travel_profiles_style  CHECK (travel_style IS NULL OR travel_style IN ('RELAXED', 'BALANCED', 'ADVENTUROUS'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE auth_tokens (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  user_id         BIGINT      NOT NULL,
  type            VARCHAR(20) NOT NULL COMMENT 'EMAIL_VERIFY: 6-digit code, 15 min (UC002); PASSWORD_RESET: link, 30 min (UC005)',
  token_hash      CHAR(64)    NOT NULL COMMENT 'SHA-256 of the code or link token, never the raw value',
  failed_attempts INT         NOT NULL DEFAULT 0 COMMENT 'Wrong code entries (max 5)',
  expires_at      DATETIME    NOT NULL,
  used_at         DATETIME    NULL COMMENT 'Single use (DR-04)',
  created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_auth_tokens_hash (token_hash),
  KEY idx_auth_tokens_user_type (user_id, type),
  KEY idx_auth_tokens_expires (expires_at),
  CONSTRAINT fk_auth_tokens_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_auth_tokens_type CHECK (type IN ('EMAIL_VERIFY', 'PASSWORD_RESET'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE user_settings (
  id                   BIGINT      NOT NULL AUTO_INCREMENT,
  user_id              BIGINT      NOT NULL,
  profile_visibility   VARCHAR(20) NOT NULL DEFAULT 'PUBLIC' COMMENT 'Who can see the profile (UC014, DR-51)',
  show_phone_number    BOOLEAN     NOT NULL DEFAULT FALSE COMMENT 'UC014',
  show_date_of_birth   BOOLEAN     NOT NULL DEFAULT FALSE COMMENT 'UC014',
  show_past_trips      BOOLEAN     NOT NULL DEFAULT TRUE  COMMENT 'UC014, UC019',
  invite_permission    VARCHAR(20) NOT NULL DEFAULT 'EVERYONE' COMMENT 'Who may invite the user to a trip',
  notify_in_app        BOOLEAN     NOT NULL DEFAULT TRUE COMMENT 'Notification settings (UC015)',
  notify_email         BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_trip          BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_invitation    BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_join_request  BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_review        BOOLEAN     NOT NULL DEFAULT TRUE COMMENT 'Group itinerary review (GBR-22)',
  notify_message       BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_expense       BOOLEAN     NOT NULL DEFAULT TRUE,
  created_at           DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_settings_user (user_id) COMMENT 'Created with the account (DR-51)',
  CONSTRAINT fk_user_settings_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_user_settings_visibility CHECK (profile_visibility IN ('PUBLIC', 'TRIP_MEMBERS', 'PRIVATE')),
  CONSTRAINT chk_user_settings_invite     CHECK (invite_permission IN ('EVERYONE', 'TRIP_MEMBERS', 'NOBODY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE id_verifications (
  id                  BIGINT       NOT NULL AUTO_INCREMENT,
  user_id             BIGINT       NOT NULL,
  id_card_image_path  VARCHAR(255) NULL COMMENT 'Front side of the ID card; private folder; set to NULL after the photo is deleted (GBR-17)',
  id_card_back_image_path VARCHAR(255) NULL COMMENT 'Back side of the ID card (UC017); private folder; set to NULL after the photo is deleted (BR-17)',
  portrait_image_path VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
  status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'Submitted in UC017; decided in UC124 / UC125',
  reviewed_by         BIGINT       NULL COMMENT 'Admin who decided',
  reject_reason       VARCHAR(500) NULL,
  reviewed_at         DATETIME     NULL,
  created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_id_verifications_status (status, created_at),
  KEY idx_id_verifications_user (user_id),
  CONSTRAINT fk_id_verifications_users    FOREIGN KEY (user_id)     REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_id_verifications_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_id_verifications_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE place – owner: Tỉnh (Tùng codes place search and route in iteration 1)
-- ---------------------------------------------------------------------

CREATE TABLE places (
  id               BIGINT        NOT NULL AUTO_INCREMENT,
  google_place_id  VARCHAR(255)  NOT NULL COMMENT 'Business identity of a place (SRS 3.2 PLACE)',
  source           VARCHAR(20)   NOT NULL DEFAULT 'GOOGLE' COMMENT 'PLACE_DB = team place database (csdl.vietnamtourism.gov.vn, searched with Qdrant); GOOGLE = found through the Places API (UC031)',
  name             VARCHAR(200)  NOT NULL,
  address          VARCHAR(300)  NULL,
  province         VARCHAR(100)  NULL COMMENT 'Destination used to build the candidate list (GBR-04)',
  place_type       VARCHAR(50)   NULL COMMENT 'e.g. ATTRACTION, RESTAURANT, CAFE, HOTEL, MUSEUM',
  latitude         DECIMAL(10,7) NULL,
  longitude        DECIMAL(10,7) NULL,
  description      VARCHAR(1000) NULL COMMENT 'Short description from the place database, embedded for Qdrant',
  ticket_price     DECIMAL(12,0) NULL COMMENT 'Usual ticket price per person, VND',
  rating           DECIMAL(2,1)  NULL COMMENT 'Google rating 0.0 – 5.0',
  opening_hours    TEXT          NULL COMMENT 'JSON: periods per weekday from the Places API',
  business_status  VARCHAR(30)   NULL COMMENT 'Places API value, e.g. OPERATIONAL, CLOSED_TEMPORARILY, CLOSED_PERMANENTLY (GBR-01)',
  vector_id        VARCHAR(64)   NULL COMMENT 'Point id of this place in Qdrant; NULL for places not in the place database',
  hours_refreshed_at DATETIME    NULL COMMENT 'Opening hours are refreshed from Google Maps when an itinerary is checked',
  created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_places_google_place_id (google_place_id),
  KEY idx_places_province_type (province, place_type),
  CONSTRAINT chk_places_source CHECK (source IN ('PLACE_DB', 'GOOGLE')),
  CONSTRAINT chk_places_rating CHECK (rating IS NULL OR rating BETWEEN 0 AND 5),
  CONSTRAINT chk_places_price  CHECK (ticket_price IS NULL OR ticket_price >= 0),
  CONSTRAINT chk_places_lat    CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
  CONSTRAINT chk_places_lng    CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE itinerary – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE trips (
  id                     BIGINT        NOT NULL AUTO_INCREMENT,
  owner_id               BIGINT        NOT NULL COMMENT 'Current Trip Owner; kept equal to the OWNER row in trip_members (DR-05)',
  title                  VARCHAR(150)  NOT NULL,
  description            VARCHAR(1000) NULL COMMENT 'Edited in UC029 / UC101',
  destination            VARCHAR(150)  NOT NULL,
  start_date             DATE          NULL COMMENT 'Optional at creation, fixed when the trip is published (UC027, UC046, DR-08)',
  end_date               DATE          NULL COMMENT 'start_date + day_count - 1 once the dates are fixed',
  day_count              TINYINT       NOT NULL DEFAULT 1 COMMENT 'Number of days, 1 - 30 (UC027, MSG43)',
  night_count            TINYINT       NOT NULL DEFAULT 0 COMMENT 'Number of nights: day_count or day_count - 1 (MSG04)',
  budget_min             DECIMAL(12,0) NULL COMMENT 'Budget range per person, lower value (UC027, DR-11)',
  budget_max             DECIMAL(12,0) NULL COMMENT 'Budget range per person, upper value',
  budget                 DECIMAL(12,0) NULL COMMENT 'Group budget = budget_max x party_size (used by the feasibility check and discovery); equals the sum of budget_items when categories are set (UC102)',
  party_size             TINYINT       NOT NULL DEFAULT 1,
  interests              VARCHAR(500)  NULL,
  travel_style           VARCHAR(20)   NULL,
  status                 VARCHAR(20)   NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT = itinerary (UC027, UC041); UPCOMING when published (UC046) or another member joins; UPCOMING -> ONGOING -> COMPLETED (JOB-01); never back to DRAFT (DR-52)',
  is_published           BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'Publish / unpublish (UC046, UC047); switched off by JOB-04',
  published_at           DATETIME      NULL,
  share_token_hash       CHAR(64)      NULL COMMENT 'View-only link (UC049), SHA-256',
  copied_from_trip_id    BIGINT        NULL COMMENT 'Source of a copied itinerary (UC050)',
  ai_options             VARCHAR(500)  NULL COMMENT 'Options ticked on the AI form, codes joined by commas (UC041); reused when the AI re-plans a part (UC042)',
  feasibility_checked_at DATETIME      NULL COMMENT 'Copy of the latest feasibility_checks row, for the itinerary list (UC026)',
  feasibility_warnings   TEXT          NULL COMMENT 'Copy of the issues of the latest check (JSON)',
  created_at             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trips_share_token (share_token_hash),
  KEY idx_trips_owner (owner_id),
  KEY idx_trips_public (is_published, status, start_date),
  CONSTRAINT fk_trips_users  FOREIGN KEY (owner_id)            REFERENCES users (id),
  CONSTRAINT fk_trips_copied FOREIGN KEY (copied_from_trip_id) REFERENCES trips (id) ON DELETE SET NULL,
  CONSTRAINT chk_trips_dates      CHECK ((start_date IS NULL AND end_date IS NULL) OR (start_date IS NOT NULL AND end_date >= start_date)),
  CONSTRAINT chk_trips_days       CHECK (day_count BETWEEN 1 AND 30 AND (night_count = day_count OR night_count = day_count - 1)),
  CONSTRAINT chk_trips_budget     CHECK (budget IS NULL OR budget >= 0),
  CONSTRAINT chk_trips_budget_range CHECK ((budget_min IS NULL OR budget_min >= 0) AND (budget_max IS NULL OR budget_max >= 0)
                                            AND (budget_min IS NULL OR budget_max IS NULL OR budget_max >= budget_min)),
  CONSTRAINT chk_trips_party_size CHECK (party_size >= 1),
  CONSTRAINT chk_trips_style      CHECK (travel_style IS NULL OR travel_style IN ('RELAXED', 'BALANCED', 'ADVENTUROUS')),
  CONSTRAINT chk_trips_status     CHECK (status IN ('DRAFT', 'UPCOMING', 'ONGOING', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE itinerary_days (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  day_number SMALLINT     NOT NULL,
  date       DATE         NULL COMMENT 'A day of the trip (DR-08); NULL until the travel dates are fixed (shown as Day 1, Day 2 ...)',
  note       VARCHAR(500) NULL,
  destination VARCHAR(150) NULL COMMENT 'Area of this day when the trip covers two destinations (UC041); NULL = trips.destination',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_itinerary_days_trip_day (trip_id, day_number),
  CONSTRAINT fk_itinerary_days_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT chk_itinerary_days_number CHECK (day_number >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE activities (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  day_id         BIGINT        NOT NULL,
  sequence       SMALLINT      NOT NULL COMMENT 'Order in the day (DR-09); not unique so that reordering (UC035) can swap rows',
  activity_type  VARCHAR(20)   NOT NULL DEFAULT 'PLACE' COMMENT 'PLACE (from places), CUSTOM (UC032), MEAL (generic meal slot) or STAY (generic overnight slot, UC041); MEAL / STAY carry an estimated price range in estimated_cost / details; how to get there is in transports',
  place_id       VARCHAR(255)  NULL COMMENT 'places.google_place_id; NULL for custom places. Name / address are copied so the plan stays readable',
  place_name     VARCHAR(200)  NOT NULL,
  address        VARCHAR(300)  NULL,
  latitude       DECIMAL(10,7) NULL,
  longitude      DECIMAL(10,7) NULL,
  start_time     TIME          NULL,
  end_time       TIME          NULL,
  estimated_cost DECIMAL(12,0) NOT NULL DEFAULT 0,
  details        VARCHAR(500)  NULL COMMENT 'Note or custom address',
  reason         VARCHAR(500)  NULL COMMENT 'Why the AI chose this place (UC041, GBR-04)',
  locked         BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'Kept when the AI regenerates its part (UC036, UC042, DR-10)',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_activities_day_seq (day_id, sequence),
  KEY idx_activities_place (place_id),
  CONSTRAINT fk_activities_itinerary_days FOREIGN KEY (day_id) REFERENCES itinerary_days (id) ON DELETE CASCADE,
  CONSTRAINT chk_activities_type  CHECK (activity_type IN ('PLACE', 'CUSTOM', 'MEAL', 'STAY')),
  CONSTRAINT chk_activities_cost  CHECK (estimated_cost >= 0),
  CONSTRAINT chk_activities_time  CHECK (start_time IS NULL OR end_time IS NULL OR end_time >= start_time),
  CONSTRAINT chk_activities_lat   CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
  CONSTRAINT chk_activities_lng   CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE budget_items (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id        BIGINT        NOT NULL,
  category       VARCHAR(20)   NOT NULL COMMENT 'Category budget (UC102); compared with expenses of the same category (UC097, DR-55)',
  planned_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_budget_items_trip_category (trip_id, category) COMMENT 'DR-35',
  CONSTRAINT fk_budget_items_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT chk_budget_items_category CHECK (category IN ('FOOD', 'TRANSPORT', 'ACCOMMODATION', 'TICKET', 'OTHER')),
  CONSTRAINT chk_budget_items_amount   CHECK (planned_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE transports (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  activity_id        BIGINT       NOT NULL COMMENT 'How the group gets to this activity (UC037 – UC040)',
  vehicle_type       VARCHAR(20)  NOT NULL,
  departure_time     DATETIME     NULL,
  arrival_time       DATETIME     NULL,
  vehicle_photo_path VARCHAR(255) NULL COMMENT 'JPG, PNG or PDF, at most 5 MB (DR-50)',
  receipt_path       VARCHAR(255) NULL COMMENT 'Booking receipt or ticket, at most 5 MB (DR-50)',
  note               VARCHAR(500) NULL COMMENT 'e.g. flight or train number, seat',
  created_by         BIGINT       NOT NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_transports_activity (activity_id) COMMENT 'At most one per activity',
  CONSTRAINT fk_transports_activities FOREIGN KEY (activity_id) REFERENCES activities (id) ON DELETE CASCADE,
  CONSTRAINT fk_transports_users      FOREIGN KEY (created_by)  REFERENCES users (id),
  CONSTRAINT chk_transports_vehicle CHECK (vehicle_type IN ('PLANE', 'TRAIN', 'COACH', 'CAR', 'MOTORBIKE', 'BOAT', 'OTHER')),
  CONSTRAINT chk_transports_time    CHECK (departure_time IS NULL OR arrival_time IS NULL OR arrival_time >= departure_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE feasibility_checks (
  id                BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id           BIGINT      NOT NULL,
  trigger_type      VARCHAR(20) NOT NULL COMMENT 'What caused the check (GBR-01: after every change)',
  score             TINYINT     NOT NULL COMMENT '100 - 15 x errors - 5 x warnings, minimum 0 (GBR-01)',
  error_count       SMALLINT    NOT NULL DEFAULT 0,
  warning_count     SMALLINT    NOT NULL DEFAULT 0,
  issues            TEXT        NULL COMMENT 'JSON array: level, rule, activity id, message (UC043)',
  fix_suggestions   TEXT        NULL COMMENT 'JSON array of AI suggestions and alternative places (UC044, GBR-19)',
  checked_with_maps BOOLEAN     NOT NULL DEFAULT TRUE COMMENT 'FALSE when Google Maps did not answer (GBR-01)',
  checked_by        BIGINT      NULL COMMENT 'User whose action started the check',
  created_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_feasibility_checks_trip_time (trip_id, created_at),
  CONSTRAINT fk_feasibility_checks_trips FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_feasibility_checks_users FOREIGN KEY (checked_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_feasibility_checks_trigger CHECK (trigger_type IN ('MANUAL_EDIT', 'AI_GENERATE', 'AI_REGENERATE', 'APPLY_FIX', 'SUGGESTION', 'RECHECK')),
  CONSTRAINT chk_feasibility_checks_score   CHECK (score BETWEEN 0 AND 100),
  CONSTRAINT chk_feasibility_checks_counts  CHECK (error_count >= 0 AND warning_count >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE ai (coins & feedback) – owner: Tùng
-- ---------------------------------------------------------------------

CREATE TABLE ai_wallets (
  id              BIGINT   NOT NULL AUTO_INCREMENT,
  user_id         BIGINT   NOT NULL,
  balance         INT      NOT NULL DEFAULT 0 COMMENT 'Current AI Coins; always equals SUM(ai_coin_transactions.amount)',
  lifetime_earned INT      NOT NULL DEFAULT 0,
  lifetime_spent  INT      NOT NULL DEFAULT 0,
  last_checkin_on DATE     NULL COMMENT 'Prevents claiming DAILY_CHECKIN twice on the same day',
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_wallets_user (user_id),
  CONSTRAINT fk_ai_wallets_users   FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_ai_wallets_totals CHECK (balance >= 0 AND lifetime_earned >= 0 AND lifetime_spent >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ai_coin_transactions (
  id              BIGINT       NOT NULL AUTO_INCREMENT,
  wallet_id       BIGINT       NOT NULL,
  user_id         BIGINT       NOT NULL,
  type            VARCHAR(30)  NOT NULL,
  amount          INT          NOT NULL COMMENT '+ earned/refunded, - spent; append-only ledger',
  balance_after   INT          NOT NULL,
  trip_id         BIGINT       NULL,
  idempotency_key VARCHAR(100) NOT NULL COMMENT 'Guarantees a reward or refund is credited at most once',
  note            VARCHAR(300) NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_coin_tx_idempotency (idempotency_key),
  KEY idx_ai_coin_tx_user_time (user_id, created_at),
  KEY idx_ai_coin_tx_type_time (type, created_at),
  CONSTRAINT fk_ai_coin_tx_wallets FOREIGN KEY (wallet_id) REFERENCES ai_wallets (id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_coin_tx_users   FOREIGN KEY (user_id)   REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_coin_tx_trips   FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE SET NULL,
  CONSTRAINT chk_ai_coin_tx_type CHECK (type IN (
    'SIGNUP_BONUS', 'REWARD_ID_VERIFY', 'DAILY_CHECKIN',
    'AI_GENERATE', 'AI_REGENERATE', 'AI_FIX_SUGGEST', 'AI_REFUND',
    'REWARD_ITINERARY_RATE', 'REWARD_PLACE_REVIEW', 'REWARD_COMPANION_RATE', 'REWARD_SHARE_TRIP',
    'ADMIN_ADJUST'
  )),
  CONSTRAINT chk_ai_coin_tx_amount CHECK (amount <> 0 AND balance_after >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ai_itinerary_ratings (
  id              BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id         BIGINT        NOT NULL,
  user_id         BIGINT        NOT NULL,
  overall_stars   TINYINT       NOT NULL,
  route_stars     TINYINT       NOT NULL COMMENT 'Travel time & area clustering reasonableness (1-5)',
  budget_stars    TINYINT       NOT NULL COMMENT 'Cost accuracy & budget fit (1-5)',
  interest_stars  TINYINT       NOT NULL COMMENT 'Persona & interest match (1-5)',
  feedback_tags   VARCHAR(200)  NULL COMMENT 'Comma-separated tags, e.g. GOOD_PACING, ACCURATE_COST, FAR_TRAVEL',
  comment         VARCHAR(1000) NOT NULL,
  rewarded_coins  INT           NOT NULL DEFAULT 0,
  created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_itinerary_ratings_trip_user (trip_id, user_id),
  CONSTRAINT fk_ai_itinerary_ratings_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_itinerary_ratings_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_ai_itinerary_ratings_stars CHECK (
    overall_stars BETWEEN 1 AND 5 AND route_stars BETWEEN 1 AND 5 AND
    budget_stars BETWEEN 1 AND 5 AND interest_stars BETWEEN 1 AND 5 AND rewarded_coins >= 0
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ai_place_reviews (
  id                   BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id              BIGINT        NOT NULL,
  activity_id          BIGINT        NULL,
  google_place_id      VARCHAR(100)  NOT NULL COMMENT 'Matches places.google_place_id for RAG enrichment',
  place_name           VARCHAR(200)  NOT NULL,
  user_id              BIGINT        NOT NULL,
  stars                TINYINT       NOT NULL,
  actual_cost_per_head DECIMAL(12,0) NULL COMMENT 'Optional verified spend per person (VND) -> +3 bonus coins',
  actual_visit_minutes SMALLINT      NULL COMMENT 'Optional verified duration (minutes) -> +3 bonus coins',
  comment              VARCHAR(1000) NOT NULL,
  rewarded_coins       INT           NOT NULL DEFAULT 0,
  created_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ai_place_reviews_trip_place_user (trip_id, google_place_id, user_id),
  KEY idx_ai_place_reviews_place (google_place_id),
  CONSTRAINT fk_ai_place_reviews_trips      FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_place_reviews_activities FOREIGN KEY (activity_id) REFERENCES activities (id) ON DELETE SET NULL,
  CONSTRAINT fk_ai_place_reviews_users      FOREIGN KEY (user_id)     REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_ai_place_reviews_stars CHECK (stars BETWEEN 1 AND 5 AND rewarded_coins >= 0),
  CONSTRAINT chk_ai_place_reviews_facts CHECK (
    (actual_cost_per_head IS NULL OR actual_cost_per_head >= 0) AND
    (actual_visit_minutes IS NULL OR actual_visit_minutes BETWEEN 10 AND 720)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE member – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE trip_members (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT      NOT NULL,
  user_id    BIGINT      NOT NULL,
  role       VARCHAR(20) NOT NULL DEFAULT 'MEMBER' COMMENT 'OWNER or MEMBER (GBR-02); exactly one OWNER per trip (DR-05, DR-44)',
  status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'LEFT (UC065) or REMOVED (UC111)',
  joined_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Earliest-joined member wins a tie (GBR-11)',
  left_at    DATETIME    NULL,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trip_members_trip_user (trip_id, user_id) COMMENT 'Rejoining reactivates the same row (DR-06)',
  KEY idx_trip_members_user_status (user_id, status),
  CONSTRAINT fk_trip_members_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_trip_members_users FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT chk_trip_members_role   CHECK (role IN ('OWNER', 'MEMBER')),
  CONSTRAINT chk_trip_members_status CHECK (status IN ('ACTIVE', 'LEFT', 'REMOVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE invitations (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id       BIGINT       NOT NULL,
  inviter_id    BIGINT       NOT NULL,
  type          VARCHAR(20)  NOT NULL COMMENT 'USER (by username) or EMAIL (UC104); LINK (UC105)',
  invitee_id    BIGINT       NULL COMMENT 'NULL for join links and not-yet-registered emails',
  invitee_email VARCHAR(100) NULL,
  message       VARCHAR(500) NULL COMMENT 'Optional note from the inviter (UC104)',
  token_hash    CHAR(64)     NULL COMMENT 'SHA-256 of the email / link token; unique (DR-46)',
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'ACCEPTED / DECLINED (UC020 – UC022), CANCELLED (UC106), REVOKED (UC107), EXPIRED (GBR-13)',
  expires_at    DATETIME     NOT NULL COMMENT 'Created + 7 days (GBR-13)',
  responded_at  DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_invitations_token (token_hash),
  KEY idx_invitations_trip_status (trip_id, status),
  KEY idx_invitations_invitee_status (invitee_id, status),
  CONSTRAINT fk_invitations_trips   FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_invitations_inviter FOREIGN KEY (inviter_id) REFERENCES users (id),
  CONSTRAINT fk_invitations_invitee FOREIGN KEY (invitee_id) REFERENCES users (id),
  CONSTRAINT chk_invitations_type   CHECK (type IN ('USER', 'EMAIL', 'LINK')),
  CONSTRAINT chk_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED', 'REVOKED', 'EXPIRED')),
  CONSTRAINT chk_invitations_target CHECK (
    (type = 'USER'  AND invitee_id IS NOT NULL) OR
    (type = 'EMAIL' AND invitee_email IS NOT NULL AND token_hash IS NOT NULL) OR
    (type = 'LINK'  AND token_hash IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE owner_elections (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id         BIGINT      NOT NULL,
  old_owner_id    BIGINT      NOT NULL COMMENT 'Owner who wants to leave (UC065)',
  new_owner_id    BIGINT      NULL,
  status          VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN for 48 hours -> COMPLETED (JOB-07); CANCELLED if the owner stays',
  method          VARCHAR(20) NULL COMMENT 'How the new owner was chosen (GBR-11, DR-43); set when COMPLETED',
  started_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deadline_at     DATETIME    NOT NULL COMMENT 'started_at + 48 hours (DR-41)',
  tie_deadline_at DATETIME    NULL COMMENT 'On a tie the former owner picks within 24 hours (GBR-11)',
  resolved_at     DATETIME    NULL,
  created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_owner_elections_trip_status (trip_id, status),
  KEY idx_owner_elections_due (status, deadline_at),
  CONSTRAINT fk_owner_elections_trips     FOREIGN KEY (trip_id)      REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_elections_old_owner FOREIGN KEY (old_owner_id) REFERENCES users (id),
  CONSTRAINT fk_owner_elections_new_owner FOREIGN KEY (new_owner_id) REFERENCES users (id),
  CONSTRAINT chk_owner_elections_status CHECK (status IN ('OPEN', 'COMPLETED', 'CANCELLED')),
  CONSTRAINT chk_owner_elections_method CHECK (method IS NULL OR method IN ('VOTE', 'TIE_PICK', 'EARLIEST_MEMBER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE owner_election_votes (
  id                       BIGINT   NOT NULL AUTO_INCREMENT,
  election_id              BIGINT   NOT NULL,
  voter_id                 BIGINT   NOT NULL COMMENT 'ACTIVE member (UC066)',
  candidate_trip_member_id BIGINT   NOT NULL COMMENT 'ACTIVE member of the same trip, not the former owner (DR-42)',
  created_at               DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at               DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_owner_election_votes_voter (election_id, voter_id) COMMENT 'One vote per member (DR-42)',
  KEY idx_owner_election_votes_candidate (candidate_trip_member_id),
  CONSTRAINT fk_owner_election_votes_owner_elections FOREIGN KEY (election_id)              REFERENCES owner_elections (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_election_votes_users           FOREIGN KEY (voter_id)                 REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_election_votes_trip_members    FOREIGN KEY (candidate_trip_member_id) REFERENCES trip_members (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE trip_criteria (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT        NOT NULL COMMENT 'Companion criteria set when publishing (UC046)',
  min_age      TINYINT       NULL,
  max_age      TINYINT       NULL,
  gender       VARCHAR(20)   NOT NULL DEFAULT 'ANY',
  min_budget   DECIMAL(12,0) NULL COMMENT 'Budget range per person, VND (GBR-21)',
  max_budget   DECIMAL(12,0) NULL,
  interests    VARCHAR(500)  NULL,
  travel_style VARCHAR(20)   NULL,
  open_slots   TINYINT       NOT NULL DEFAULT 1 COMMENT 'Places available; decreases when a join request is approved (DR-15)',
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trip_criteria_trip (trip_id),
  CONSTRAINT fk_trip_criteria_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT chk_trip_criteria_age    CHECK (min_age IS NULL OR max_age IS NULL OR max_age >= min_age),
  CONSTRAINT chk_trip_criteria_gender CHECK (gender IN ('ANY', 'MALE', 'FEMALE')),
  CONSTRAINT chk_trip_criteria_budget CHECK ((min_budget IS NULL OR min_budget >= 0) AND (max_budget IS NULL OR max_budget >= 0)
                                             AND (min_budget IS NULL OR max_budget IS NULL OR max_budget >= min_budget)),
  CONSTRAINT chk_trip_criteria_style  CHECK (travel_style IS NULL OR travel_style IN ('RELAXED', 'BALANCED', 'ADVENTUROUS')),
  CONSTRAINT chk_trip_criteria_slots  CHECK (open_slots >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE itinerary_reviews (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT      NOT NULL,
  version      INT         NOT NULL COMMENT '1, 2, 3 … each time the Trip Owner submits the itinerary (UC103)',
  submitted_by BIGINT      NOT NULL,
  status       VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN -> CONFIRMED or CHANGES_REQUESTED; SUPERSEDED when the owner edits during the review (GBR-22)',
  deadline_at  DATETIME    NOT NULL COMMENT 'Submitted + 48 hours (GBR-22)',
  closed_at    DATETIME    NULL,
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_itinerary_reviews_trip_version (trip_id, version),
  KEY idx_itinerary_reviews_due (status, deadline_at),
  CONSTRAINT fk_itinerary_reviews_trips FOREIGN KEY (trip_id)      REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_itinerary_reviews_users FOREIGN KEY (submitted_by) REFERENCES users (id),
  CONSTRAINT chk_itinerary_reviews_status  CHECK (status IN ('OPEN', 'CONFIRMED', 'CHANGES_REQUESTED', 'SUPERSEDED')),
  CONSTRAINT chk_itinerary_reviews_version CHECK (version >= 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE review_votes (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  review_id  BIGINT       NOT NULL,
  voter_id   BIGINT       NOT NULL COMMENT 'ACTIVE member of the trip, not the Trip Owner (UC059, UC060)',
  decision   VARCHAR(20)  NOT NULL,
  reason     VARCHAR(500) NULL COMMENT 'Required when changes are requested (GBR-22, DR-53)',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_votes_review_voter (review_id, voter_id),
  CONSTRAINT fk_review_votes_itinerary_reviews FOREIGN KEY (review_id) REFERENCES itinerary_reviews (id) ON DELETE CASCADE,
  CONSTRAINT fk_review_votes_users             FOREIGN KEY (voter_id)  REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_review_votes_decision CHECK (decision IN ('APPROVE', 'REQUEST_CHANGES')),
  CONSTRAINT chk_review_votes_reason   CHECK (decision = 'APPROVE' OR reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE discovery – owner: Tỉnh
-- ---------------------------------------------------------------------

CREATE TABLE join_requests (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id       BIGINT       NOT NULL,
  user_id       BIGINT       NOT NULL COMMENT 'The person who would join',
  type          VARCHAR(20)  NOT NULL DEFAULT 'REQUEST' COMMENT 'REQUEST = sent by the user (UC051); SUGGESTION = suggested by a member (UC064); both decided in UC109 / UC110',
  suggested_by  BIGINT       NULL COMMENT 'Trip Member who made the suggestion (DR-45)',
  message       VARCHAR(500) NULL,
  match_score   DECIMAL(5,2) NULL COMMENT 'Match % when the request was sent (GBR-21)',
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'APPROVED / REJECTED (UC109, UC110), CANCELLED (UC024), EXPIRED (GBR-03, JOB-02)',
  invitation_id BIGINT       NULL COMMENT 'Invitation sent when a suggestion is approved (GBR-18)',
  responded_at  DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Expires 72 hours later (GBR-03, JOB-02)',
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_join_requests_trip_status (trip_id, status),
  KEY idx_join_requests_user_status (user_id, status),
  KEY idx_join_requests_pending (status, created_at),
  CONSTRAINT fk_join_requests_trips       FOREIGN KEY (trip_id)       REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_join_requests_users       FOREIGN KEY (user_id)       REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_join_requests_suggester   FOREIGN KEY (suggested_by)  REFERENCES users (id),
  CONSTRAINT fk_join_requests_invitations FOREIGN KEY (invitation_id) REFERENCES invitations (id) ON DELETE SET NULL,
  CONSTRAINT chk_join_requests_type   CHECK ((type = 'REQUEST' AND suggested_by IS NULL) OR (type = 'SUGGESTION' AND suggested_by IS NOT NULL)),
  CONSTRAINT chk_join_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED', 'EXPIRED')),
  CONSTRAINT chk_join_requests_score  CHECK (match_score IS NULL OR match_score BETWEEN 0 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE favorite_trips (
  id         BIGINT   NOT NULL AUTO_INCREMENT,
  user_id    BIGINT   NOT NULL,
  trip_id    BIGINT   NOT NULL COMMENT 'Published trips only (UC052 – UC054, DR-36)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_favorite_trips_user_trip (user_id, trip_id) COMMENT 'DR-36',
  CONSTRAINT fk_favorite_trips_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_favorite_trips_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE community – owner: Long
-- ---------------------------------------------------------------------

CREATE TABLE posts (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT      NOT NULL,
  author_id  BIGINT      NOT NULL,
  content    TEXT        NOT NULL COMMENT 'UC082 – UC084',
  status     VARCHAR(20) NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin (UC128)',
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_posts_trip_time (trip_id, created_at),
  CONSTRAINT fk_posts_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_posts_users FOREIGN KEY (author_id) REFERENCES users (id),
  CONSTRAINT chk_posts_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE album_folders (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT       NOT NULL COMMENT 'The trip this folder belongs to (UC157)',
  name        VARCHAR(100) NOT NULL COMMENT 'Folder name, e.g. Chung, Ngày 1, v.v.',
  created_by  BIGINT       NOT NULL COMMENT 'The user who created this folder',
  is_default  BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE for default folder Chung, cannot be renamed or deleted',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_album_folders_trip_name (trip_id, name),
  KEY idx_album_folders_trip (trip_id),
  CONSTRAINT fk_album_folders_trips FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_album_folders_users FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE photos (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT       NOT NULL COMMENT 'Every photo belongs to the group album of its trip (UC088 – UC090)',
  uploaded_by BIGINT       NOT NULL,
  post_id     BIGINT       NULL COMMENT 'Set when the photo was attached to a post (UC082)',
  folder_id   BIGINT       NULL COMMENT 'The album folder this photo belongs to (album_folders.id)',
  file_path   VARCHAR(255) NOT NULL,
  caption     VARCHAR(300) NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_photos_trip_time (trip_id, created_at),
  KEY idx_photos_post (post_id),
  KEY idx_photos_folder (folder_id),
  CONSTRAINT fk_photos_trips   FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_photos_users   FOREIGN KEY (uploaded_by) REFERENCES users (id),
  CONSTRAINT fk_photos_posts   FOREIGN KEY (post_id)     REFERENCES posts (id) ON DELETE CASCADE,
  CONSTRAINT fk_photos_folders FOREIGN KEY (folder_id)   REFERENCES album_folders (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE comments (
  id         BIGINT        NOT NULL AUTO_INCREMENT,
  post_id    BIGINT        NOT NULL,
  author_id  BIGINT        NOT NULL,
  content    VARCHAR(1000) NOT NULL COMMENT 'UC085 – UC087',
  status     VARCHAR(20)   NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin (UC128)',
  created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_comments_post_time (post_id, created_at),
  CONSTRAINT fk_comments_posts FOREIGN KEY (post_id)   REFERENCES posts (id) ON DELETE CASCADE,
  CONSTRAINT fk_comments_users FOREIGN KEY (author_id) REFERENCES users (id),
  CONSTRAINT chk_comments_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE messages (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT        NOT NULL,
  sender_id   BIGINT        NOT NULL,
  content     VARCHAR(1000) NULL COMMENT 'At most 1,000 characters (UC069, GBR-08)',
  image_paths VARCHAR(1500) NULL COMMENT 'JSON array, at most 5 images of 5 MB (GBR-08)',
  status      VARCHAR(20)   NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin when reported (UC128, GBR-10)',
  created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_messages_trip_time (trip_id, created_at),
  CONSTRAINT fk_messages_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_messages_users FOREIGN KEY (sender_id) REFERENCES users (id),
  CONSTRAINT chk_messages_status CHECK (status IN ('VISIBLE', 'HIDDEN')),
  CONSTRAINT chk_messages_body   CHECK (content IS NOT NULL OR image_paths IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE groupplan – owner: Long
-- ---------------------------------------------------------------------

CREATE TABLE activity_suggestions (
  id                   BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id              BIGINT       NOT NULL,
  suggested_by         BIGINT       NOT NULL COMMENT 'ACTIVE member (UC070, DR-30)',
  place_id             VARCHAR(255) NULL COMMENT 'places.google_place_id when a place was chosen',
  activity_name        VARCHAR(200) NOT NULL,
  description          VARCHAR(500) NULL,
  status               VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'ACCEPTED (UC112) or REJECTED (UC113) by the owner (DR-31)',
  accepted_activity_id BIGINT       NULL COMMENT 'Activity created when the suggestion is accepted (DR-31)',
  responded_at         DATETIME     NULL,
  created_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_activity_suggestions_trip_status (trip_id, status),
  CONSTRAINT fk_activity_suggestions_trips      FOREIGN KEY (trip_id)              REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_activity_suggestions_users      FOREIGN KEY (suggested_by)         REFERENCES users (id),
  CONSTRAINT fk_activity_suggestions_activities FOREIGN KEY (accepted_activity_id) REFERENCES activities (id) ON DELETE SET NULL,
  CONSTRAINT chk_activity_suggestions_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE polls (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  creator_id BIGINT       NOT NULL,
  question   VARCHAR(300) NOT NULL COMMENT 'UC072, UC073',
  status     VARCHAR(20)  NOT NULL DEFAULT 'OPEN' COMMENT 'CLOSED in UC074; votes only while OPEN (DR-33)',
  closed_at  DATETIME     NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_polls_trip_status (trip_id, status),
  CONSTRAINT fk_polls_trips FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_polls_users FOREIGN KEY (creator_id) REFERENCES users (id),
  CONSTRAINT chk_polls_status CHECK (status IN ('OPEN', 'CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE poll_options (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  poll_id       BIGINT       NOT NULL COMMENT 'At least two options per poll (DR-33)',
  option_text   VARCHAR(200) NOT NULL,
  display_order SMALLINT     NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_poll_options_poll (poll_id, display_order),
  CONSTRAINT fk_poll_options_polls FOREIGN KEY (poll_id) REFERENCES polls (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE poll_votes (
  id             BIGINT   NOT NULL AUTO_INCREMENT,
  poll_id        BIGINT   NOT NULL,
  poll_option_id BIGINT   NOT NULL,
  user_id        BIGINT   NOT NULL COMMENT 'UC076',
  created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_poll_votes_poll_user (poll_id, user_id) COMMENT 'One vote per member per poll (DR-32)',
  KEY idx_poll_votes_option (poll_option_id),
  CONSTRAINT fk_poll_votes_polls        FOREIGN KEY (poll_id)        REFERENCES polls (id) ON DELETE CASCADE,
  CONSTRAINT fk_poll_votes_poll_options FOREIGN KEY (poll_option_id) REFERENCES poll_options (id) ON DELETE CASCADE,
  CONSTRAINT fk_poll_votes_users        FOREIGN KEY (user_id)        REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE checklist_items (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT       NOT NULL,
  created_by   BIGINT       NOT NULL,
  assigned_to  BIGINT       NULL COMMENT 'Member of the trip (UC094, DR-34)',
  item_name    VARCHAR(200) NOT NULL COMMENT 'UC092, UC093',
  is_completed BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'UC095',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_checklist_items_trip (trip_id, is_completed),
  CONSTRAINT fk_checklist_items_trips    FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_checklist_items_creator  FOREIGN KEY (created_by)  REFERENCES users (id),
  CONSTRAINT fk_checklist_items_assignee FOREIGN KEY (assigned_to) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE group_notes (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  created_by BIGINT       NOT NULL,
  title      VARCHAR(150) NOT NULL COMMENT 'e.g. Wi-Fi password, hotlines (UC077 – UC080)',
  content    TEXT         NOT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_group_notes_trip (trip_id),
  CONSTRAINT fk_group_notes_trips FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_group_notes_users FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE place (continued) – live location
-- ---------------------------------------------------------------------

CREATE TABLE location_shares (
  id         BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT        NOT NULL,
  user_id    BIGINT        NOT NULL,
  latitude   DECIMAL(10,7) NOT NULL,
  longitude  DECIMAL(10,7) NOT NULL,
  is_active  BOOLEAN       NOT NULL DEFAULT TRUE COMMENT 'Sharing on / off (UC061); only the latest position is kept (GBR-12, DR-47)',
  created_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_location_shares_trip_user (trip_id, user_id),
  CONSTRAINT fk_location_shares_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_location_shares_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_location_shares_lat CHECK (latitude BETWEEN -90 AND 90),
  CONSTRAINT chk_location_shares_lng CHECK (longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE expense – owner: Tỉnh
-- ---------------------------------------------------------------------

CREATE TABLE expense_splits (
  id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'One closed round of the expense book (UC165 - UC167, SCR-58)',
  trip_id       BIGINT        NOT NULL,
  round_no      INT           NOT NULL COMMENT '1, 2, 3 ... per trip, in closing order (BR-42)',
  note          VARCHAR(255)  NULL,
  total_amount  DECIMAL(14,0) NOT NULL COMMENT 'Sum of the expenses of the round, copied when it is closed',
  expense_count INT           NOT NULL,
  from_date     DATE          NULL COMMENT 'First and last expense_date of the round',
  to_date       DATE          NULL,
  closed_by     BIGINT        NULL COMMENT 'Trip Owner who closed the books (BR-42)',
  closed_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_expense_splits_trip_round (trip_id, round_no),
  CONSTRAINT fk_expense_splits_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_expense_splits_users FOREIGN KEY (closed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_expense_splits_round CHECK (round_no > 0),
  CONSTRAINT chk_expense_splits_total CHECK (total_amount >= 0 AND expense_count > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE expenses (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT        NOT NULL,
  payer_id     BIGINT        NOT NULL COMMENT 'Member who paid (DR-21)',
  description  VARCHAR(255)  NOT NULL,
  amount       DECIMAL(12,0) NOT NULL,
  category     VARCHAR(20)   NOT NULL DEFAULT 'OTHER' COMMENT 'Same categories as budget_items (DR-55)',
  split_type   VARCHAR(20)   NOT NULL DEFAULT 'EQUAL' COMMENT 'EQUAL: remainder goes to the payer (DR-23)',
  expense_date DATE          NOT NULL,
  split_id     BIGINT        NULL COMMENT 'Closed round (UC165); NULL = open round. Set: cannot be edited or deleted (BR-43)',
  created_by   BIGINT        NULL COMMENT 'Member who recorded it (UC114); that member and the Trip Owner may edit or delete it (GBR-02)',
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_expenses_trip_date (trip_id, expense_date),
  KEY idx_expenses_split (split_id),
  CONSTRAINT fk_expenses_splits  FOREIGN KEY (split_id)   REFERENCES expense_splits (id) ON DELETE SET NULL,
  CONSTRAINT fk_expenses_trips   FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_expenses_users   FOREIGN KEY (payer_id)   REFERENCES users (id),
  CONSTRAINT fk_expenses_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_expenses_amount   CHECK (amount > 0),
  CONSTRAINT chk_expenses_split    CHECK (split_type IN ('EQUAL', 'CUSTOM')),
  CONSTRAINT chk_expenses_category CHECK (category IN ('FOOD', 'TRANSPORT', 'ACCOMMODATION', 'TICKET', 'OTHER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE expense_shares (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  expense_id   BIGINT        NOT NULL,
  user_id      BIGINT        NOT NULL,
  share_amount DECIMAL(12,0) NOT NULL COMMENT 'Shares add up to the expense amount (DR-22)',
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_expense_shares_expense_user (expense_id, user_id) COMMENT 'Each member once per expense (DR-22)',
  KEY idx_expense_shares_user (user_id),
  CONSTRAINT fk_expense_shares_expenses FOREIGN KEY (expense_id) REFERENCES expenses (id) ON DELETE CASCADE,
  CONSTRAINT fk_expense_shares_users    FOREIGN KEY (user_id)    REFERENCES users (id),
  CONSTRAINT chk_expense_shares_amount CHECK (share_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE settlements (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT        NOT NULL,
  debtor_id    BIGINT        NOT NULL COMMENT 'Member who owes money and marks the transfer as sent (UC099)',
  creditor_id  BIGINT        NOT NULL COMMENT 'Member who receives it and confirms (UC100)',
  amount       DECIMAL(12,0) NOT NULL,
  status       VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING = marked as sent; CONFIRMED by the creditor (GBR-23)',
  sent_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  confirmed_at DATETIME      NULL,
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_settlements_trip_status (trip_id, status),
  KEY idx_settlements_creditor (creditor_id, status),
  CONSTRAINT fk_settlements_trips    FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_settlements_debtor   FOREIGN KEY (debtor_id)   REFERENCES users (id),
  CONSTRAINT fk_settlements_creditor FOREIGN KEY (creditor_id) REFERENCES users (id),
  CONSTRAINT chk_settlements_amount CHECK (amount > 0),
  CONSTRAINT chk_settlements_people CHECK (debtor_id <> creditor_id),
  CONSTRAINT chk_settlements_status CHECK (status IN ('PENDING', 'CONFIRMED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE history – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE companion_reviews (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT 'ERD entity MEMBER RATING (UC067)',
  trip_id        BIGINT        NOT NULL,
  reviewer_id    BIGINT        NOT NULL,
  reviewee_id    BIGINT        NOT NULL,
  rating         TINYINT       NOT NULL COMMENT '1 – 5 stars (GBR-14, DR-38)',
  criteria_score TINYINT       NULL COMMENT 'Only when the reviewee is the Trip Owner',
  comment        VARCHAR(1000) NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_companion_reviews_pair (trip_id, reviewer_id, reviewee_id) COMMENT 'Once per pair (DR-38)',
  KEY idx_companion_reviews_reviewee (reviewee_id),
  CONSTRAINT fk_companion_reviews_trips    FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_companion_reviews_reviewer FOREIGN KEY (reviewer_id) REFERENCES users (id),
  CONSTRAINT fk_companion_reviews_reviewee FOREIGN KEY (reviewee_id) REFERENCES users (id),
  CONSTRAINT chk_companion_reviews_rating   CHECK (rating BETWEEN 1 AND 5),
  CONSTRAINT chk_companion_reviews_criteria CHECK (criteria_score IS NULL OR criteria_score BETWEEN 1 AND 5),
  CONSTRAINT chk_companion_reviews_self     CHECK (reviewer_id <> reviewee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE recommended_trips (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT       NOT NULL COMMENT 'COMPLETED trip shared by its owner (UC117, GBR-15, DR-48), or a sample itinerary of the account vietmate.official',
  shared_by   BIGINT       NOT NULL,
  title       VARCHAR(150) NOT NULL,
  summary     TEXT         NULL,
  status      VARCHAR(20)  NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin when a report is handled (UC128); the row is deleted in UC118',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_recommended_trips_trip (trip_id),
  KEY idx_recommended_trips_status (status, created_at),
  CONSTRAINT fk_recommended_trips_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_recommended_trips_users FOREIGN KEY (shared_by) REFERENCES users (id),
  CONSTRAINT chk_recommended_trips_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE notification – owner: Long (Ánh codes the notification page)
-- ---------------------------------------------------------------------

CREATE TABLE notifications (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL COMMENT 'Visible only to this user (DR-27)',
  type       VARCHAR(30)  NOT NULL COMMENT 'e.g. INVITATION, JOIN_REQUEST, REVIEW, OWNER_ELECTION, POLL, MESSAGE, EXPENSE, SETTLEMENT, VERIFICATION, REPORT, BANNER, AD_STATEMENT, AD_PAYMENT, SYSTEM',
  title      VARCHAR(150) NULL,
  content    VARCHAR(500) NOT NULL,
  link       VARCHAR(255) NULL,
  is_read    BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'UNREAD -> READ when opened (UC018)',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_notifications_user_read (user_id, is_read, created_at),
  CONSTRAINT fk_notifications_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE admin – owner: Tỉnh
-- ---------------------------------------------------------------------

CREATE TABLE report_categories (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  name        VARCHAR(100) NOT NULL,
  description VARCHAR(300) NULL,
  is_visible  BOOLEAN      NOT NULL DEFAULT TRUE COMMENT 'Hidden / shown in UC132; a used category is hidden, never deleted (DR-39)',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_categories_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE violation_reports (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  reporter_id        BIGINT        NOT NULL COMMENT 'UC025',
  report_category_id BIGINT        NOT NULL,
  target_type        VARCHAR(20)   NOT NULL COMMENT 'Exactly one object (DR-25, DR-40); a recommended trip is reported as TRIP',
  target_id          BIGINT        NOT NULL COMMENT 'id in the table named by target_type',
  description        VARCHAR(1000) NULL,
  status             VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'DISMISSED (UC127) or RESOLVED (UC128); never reopened (DR-26)',
  handled_by         BIGINT        NULL COMMENT 'User with role ADMIN (DR-26)',
  action             VARCHAR(20)   NULL,
  handling_note      VARCHAR(500)  NULL,
  handled_at         DATETIME      NULL,
  created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_violation_reports_status (status, created_at),
  KEY idx_violation_reports_target (target_type, target_id),
  CONSTRAINT fk_violation_reports_reporter          FOREIGN KEY (reporter_id)        REFERENCES users (id),
  CONSTRAINT fk_violation_reports_report_categories FOREIGN KEY (report_category_id) REFERENCES report_categories (id),
  CONSTRAINT fk_violation_reports_handler           FOREIGN KEY (handled_by)         REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_violation_reports_target CHECK (target_type IN ('TRIP', 'PROFILE', 'POST', 'COMMENT', 'MESSAGE')),
  CONSTRAINT chk_violation_reports_status CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
  CONSTRAINT chk_violation_reports_action CHECK (action IS NULL OR action IN ('HIDE_CONTENT', 'UNPUBLISH_TRIP', 'LOCK_ACCOUNT', 'NONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE advertising – owner: Bắc (FE-09, BF-05, UC133 – UC154, BR-26 – BR-33)
-- Prepaid wallet model agreed on 19/11/2026: the partner tops up a wallet by bank
-- transfer (at least 200,000 VND, confirmed by the Admin) and runs campaigns; each valid
-- click costs the price in force for the position (2,000 VND home page, 1,500 VND
-- province pages). Daily budget at least 20,000 VND, optional total budget, 1 – 3
-- banners per campaign. No withdrawal, no billing cycles.
-- ---------------------------------------------------------------------

CREATE TABLE partners (
  id                     BIGINT        NOT NULL AUTO_INCREMENT,
  user_id                BIGINT        NOT NULL COMMENT 'ID-verified Traveler who registered as a partner (UC133, BR-26)',
  business_name          VARCHAR(150)  NOT NULL,
  business_type          VARCHAR(30)   NOT NULL COMMENT 'HOTEL, RESTAURANT, TOUR, TRANSPORT, SHOP, OTHER',
  tax_code               VARCHAR(14)   NOT NULL COMMENT '10 digits, or 10 digits + "-" + 3 digits for a branch (BR-34, MSG114); unique (MSG115)',
  licence_path           VARCHAR(300)  NOT NULL COMMENT 'Business licence (JPG / PNG / PDF, at most 5 MB) under private/partner-licences; shown only to the partner and the Admin (BR-34)',
  verification_status    VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / APPROVED / REJECTED by the Admin (UC155, UC156); only APPROVED partners top up and create campaigns (BR-34, MSG116)',
  reviewed_by            BIGINT        NULL COMMENT 'Admin who approved or rejected the documents',
  reviewed_at            DATETIME      NULL,
  reject_reason          VARCHAR(500)  NULL,
  address                VARCHAR(300)  NULL,
  phone_number           VARCHAR(20)   NOT NULL,
  contact_email          VARCHAR(100)  NOT NULL,
  wallet_balance         DECIMAL(12,0) NOT NULL DEFAULT 0 COMMENT 'Always the sum of ad_wallet_transactions.amount of the partner; never negative (BR-27)',
  status                 VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / LOCKED by the Admin (UC152); a LOCKED partner keeps the wallet, its campaigns are SUSPENDED',
  locked_reason          VARCHAR(500)  NULL,
  low_balance_alerted_on DATE          NULL COMMENT 'Last day JOB-10 sent MSG110 / MSG111 (at most once a day)',
  created_at             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_partners_user (user_id) COMMENT 'At most one partner profile per user (BR-26)',
  UNIQUE KEY uk_partners_tax_code (tax_code) COMMENT 'One partner profile per tax code (BR-34, MSG115)',
  KEY idx_partners_verification (verification_status),
  CONSTRAINT fk_partners_users FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT fk_partners_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id),
  CONSTRAINT chk_partners_type    CHECK (business_type IN ('HOTEL', 'RESTAURANT', 'TOUR', 'TRANSPORT', 'SHOP', 'OTHER')),
  CONSTRAINT chk_partners_status  CHECK (status IN ('ACTIVE', 'LOCKED')),
  CONSTRAINT chk_partners_balance CHECK (wallet_balance >= 0),
  CONSTRAINT chk_partners_locked  CHECK (status <> 'LOCKED' OR locked_reason IS NOT NULL),
  CONSTRAINT chk_partners_verification CHECK (verification_status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT chk_partners_rejected     CHECK (verification_status <> 'REJECTED' OR reject_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_prices (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  placement      VARCHAR(20)   NOT NULL COMMENT 'HOME = columns of the home page (nationwide campaigns), PROVINCE = trip, place and itinerary pages',
  cpc_price      DECIMAL(12,0) NOT NULL COMMENT 'Price of one valid click (UC135, UC144)',
  effective_from DATE          NOT NULL COMMENT 'Old prices are kept; a click costs the price in force on its day (BR-31)',
  created_by     BIGINT        NULL COMMENT 'Admin who set the price; NULL for the initial prices',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_prices_placement_from (placement, effective_from),
  CONSTRAINT fk_ad_prices_users FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_prices_placement CHECK (placement IN ('HOME', 'PROVINCE')),
  CONSTRAINT chk_ad_prices_amount    CHECK (cpc_price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_campaigns (
  id               BIGINT        NOT NULL AUTO_INCREMENT,
  partner_id       BIGINT        NOT NULL,
  name             VARCHAR(100)  NOT NULL,
  placement        VARCHAR(20)   NOT NULL COMMENT 'HOME or PROVINCE',
  target_province  VARCHAR(100)  NULL COMMENT 'Province / city of the place database; NULL = nationwide (always NULL for HOME)',
  start_date       DATE          NOT NULL,
  end_date         DATE          NULL COMMENT 'NULL = no end date',
  daily_budget     DECIMAL(12,0) NOT NULL COMMENT 'At least 20,000 VND (BR-29, MSG108)',
  total_budget     DECIMAL(12,0) NULL COMMENT 'NULL = no total limit; otherwise not below the daily budget',
  spent_today      DECIMAL(12,0) NOT NULL DEFAULT 0,
  spent_date       DATE          NULL COMMENT 'Day spent_today belongs to; another day counts as 0 (reset by JOB-08)',
  spent_total      DECIMAL(12,0) NOT NULL DEFAULT 0,
  status           VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING -> ACTIVE (a banner approved, UC145) or REJECTED (UC146); PAUSED (UC139); SUSPENDED (UC149, UC152); ENDED (JOB-09); CANCELLED (UC139)',
  suspended_reason VARCHAR(500)  NULL,
  activated_at     DATETIME      NULL COMMENT 'First approval; the 5 slots of a position and province go to the earliest (BR-30)',
  ended_at         DATETIME      NULL,
  created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_campaigns_partner_status (partner_id, status),
  KEY idx_ad_campaigns_placement_status (placement, status, target_province),
  CONSTRAINT fk_ad_campaigns_partners FOREIGN KEY (partner_id) REFERENCES partners (id),
  CONSTRAINT chk_ad_campaigns_placement CHECK (placement IN ('HOME', 'PROVINCE')),
  CONSTRAINT chk_ad_campaigns_home      CHECK (placement <> 'HOME' OR target_province IS NULL),
  CONSTRAINT chk_ad_campaigns_dates     CHECK (end_date IS NULL OR end_date >= start_date),
  CONSTRAINT chk_ad_campaigns_budget    CHECK (daily_budget >= 20000 AND (total_budget IS NULL OR total_budget >= daily_budget)),
  CONSTRAINT chk_ad_campaigns_spent     CHECK (spent_today >= 0 AND spent_total >= 0),
  CONSTRAINT chk_ad_campaigns_status    CHECK (status IN ('PENDING', 'REJECTED', 'ACTIVE', 'PAUSED', 'SUSPENDED', 'ENDED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_banners (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  campaign_id        BIGINT       NOT NULL COMMENT 'One to three banners per campaign (BR-29)',
  title              VARCHAR(60)  NOT NULL,
  image_path         VARCHAR(255) NOT NULL,
  target_url         VARCHAR(500) NOT NULL,
  status             VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING -> APPROVED (UC145) or REJECTED (UC146); REMOVED by the partner',
  reject_reason      VARCHAR(500) NULL,
  reviewed_by        BIGINT       NULL,
  reviewed_at        DATETIME     NULL,
  has_pending_change BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'An edit of an APPROVED banner waits for review; the old content keeps running (UC138)',
  pending_title      VARCHAR(60)  NULL,
  pending_image_path VARCHAR(255) NULL,
  pending_target_url VARCHAR(500) NULL,
  last_shown_at      DATETIME     NULL COMMENT 'Rotation: the banner shown least recently goes first (BR-30)',
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_banners_campaign_status (campaign_id, status),
  CONSTRAINT fk_ad_banners_ad_campaigns FOREIGN KEY (campaign_id) REFERENCES ad_campaigns (id),
  CONSTRAINT fk_ad_banners_reviewer     FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_banners_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REMOVED')),
  CONSTRAINT chk_ad_banners_reason CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_topups (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  partner_id         BIGINT        NOT NULL,
  amount             DECIMAL(12,0) NOT NULL COMMENT 'Amount the partner says it transfers; at least 200,000 VND (BR-28, MSG106)',
  transfer_code      VARCHAR(20)   NOT NULL COMMENT 'Text the transfer must contain, e.g. VM NAP 000123 (UC141)',
  bank_reference     VARCHAR(50)   NULL COMMENT 'Bank transaction code reported by the partner (UC142)',
  transferred_at     DATETIME      NULL,
  receipt_image_path VARCHAR(255)  NULL,
  reported_at        DATETIME      NULL COMMENT 'NULL = transfer not reported yet; the Admin queue shows only reported top-ups',
  received_amount    DECIMAL(12,0) NULL COMMENT 'Amount the Admin found on the bank statement; credited to the wallet (BR-28)',
  approved_reference VARCHAR(50)   NULL COMMENT 'Copy of bank_reference set on approval only, so one bank code serves one approved top-up (MSG107)',
  status             VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING -> APPROVED (UC147) / REJECTED (UC148); CANCELLED by the partner',
  reject_reason      VARCHAR(500)  NULL,
  reviewed_by        BIGINT        NULL,
  reviewed_at        DATETIME      NULL,
  created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_topups_transfer_code (transfer_code),
  UNIQUE KEY uk_ad_topups_approved_reference (approved_reference),
  KEY idx_ad_topups_partner (partner_id, created_at),
  KEY idx_ad_topups_status (status, reported_at),
  CONSTRAINT fk_ad_topups_partners FOREIGN KEY (partner_id)  REFERENCES partners (id),
  CONSTRAINT fk_ad_topups_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_topups_amount   CHECK (amount >= 200000 AND (received_amount IS NULL OR received_amount > 0)),
  CONSTRAINT chk_ad_topups_status   CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  CONSTRAINT chk_ad_topups_approved CHECK (status <> 'APPROVED' OR (received_amount IS NOT NULL AND approved_reference IS NOT NULL)),
  CONSTRAINT chk_ad_topups_reason   CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_impressions (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  banner_id    BIGINT      NOT NULL,
  campaign_id  BIGINT      NOT NULL,
  page         VARCHAR(30) NOT NULL COMMENT 'HOME, TRIP, ITINERARY',
  province     VARCHAR(100) NULL COMMENT 'Province of the page; NULL on the home page',
  session_hash CHAR(64)    NOT NULL COMMENT 'SHA-256 of the session id; no personal data (BR-31)',
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_impressions_created (created_at) COMMENT 'Rows older than 90 days are deleted (JOB-05)',
  CONSTRAINT fk_ad_impressions_ad_banners   FOREIGN KEY (banner_id)   REFERENCES ad_banners (id),
  CONSTRAINT fk_ad_impressions_ad_campaigns FOREIGN KEY (campaign_id) REFERENCES ad_campaigns (id),
  CONSTRAINT chk_ad_impressions_page CHECK (page IN ('HOME', 'TRIP', 'ITINERARY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_clicks (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  banner_id      BIGINT        NOT NULL,
  campaign_id    BIGINT        NOT NULL,
  impression_id  BIGINT        NULL COMMENT 'NULL when the token was missing, forged or expired (NO_IMPRESSION)',
  session_hash   CHAR(64)      NOT NULL,
  ip_hash        CHAR(64)      NOT NULL COMMENT 'SHA-256 of the address; more than 20 clicks per hour = SUSPICIOUS',
  clicked_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_valid       BOOLEAN       NOT NULL,
  invalid_reason VARCHAR(20)   NULL,
  charged_amount DECIMAL(12,0) NOT NULL DEFAULT 0 COMMENT 'Price taken from the wallet; 0 for an invalid click (BR-31)',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_clicks_campaign_session (campaign_id, session_hash, clicked_at),
  KEY idx_ad_clicks_ip (ip_hash, clicked_at),
  KEY idx_ad_clicks_clicked (clicked_at),
  CONSTRAINT fk_ad_clicks_ad_banners   FOREIGN KEY (banner_id)   REFERENCES ad_banners (id),
  CONSTRAINT fk_ad_clicks_ad_campaigns FOREIGN KEY (campaign_id) REFERENCES ad_campaigns (id),
  CONSTRAINT chk_ad_clicks_reason CHECK ((is_valid = TRUE AND invalid_reason IS NULL AND charged_amount > 0) OR
                                         (is_valid = FALSE AND charged_amount = 0 AND invalid_reason IN
                                          ('NO_IMPRESSION', 'DUPLICATE', 'OWN_CLICK', 'SUSPICIOUS', 'BOT', 'NOT_ELIGIBLE')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_click_disputes (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  partner_id     BIGINT        NOT NULL,
  campaign_id    BIGINT        NOT NULL,
  from_date      DATE          NOT NULL COMMENT 'Within the last 7 days (BR-32, MSG112)',
  to_date        DATE          NOT NULL,
  content        VARCHAR(1000) NOT NULL,
  charged_amount DECIMAL(12,0) NOT NULL COMMENT 'Valid-click charges of the campaign in the dates when the dispute was sent; the refund cannot exceed it',
  status         VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING -> ACCEPTED (refund) or REJECTED (UC154)',
  refund_amount  DECIMAL(12,0) NULL,
  admin_note     VARCHAR(500)  NULL,
  reviewed_by    BIGINT        NULL,
  reviewed_at    DATETIME      NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_click_disputes_status (status, created_at),
  CONSTRAINT fk_ad_click_disputes_partners     FOREIGN KEY (partner_id)  REFERENCES partners (id),
  CONSTRAINT fk_ad_click_disputes_ad_campaigns FOREIGN KEY (campaign_id) REFERENCES ad_campaigns (id),
  CONSTRAINT fk_ad_click_disputes_reviewer     FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_click_disputes_dates  CHECK (to_date >= from_date),
  CONSTRAINT chk_ad_click_disputes_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
  CONSTRAINT chk_ad_click_disputes_refund CHECK (refund_amount IS NULL OR (refund_amount > 0 AND refund_amount <= charged_amount)),
  CONSTRAINT chk_ad_click_disputes_result CHECK (status = 'PENDING' OR admin_note IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_wallet_transactions (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  partner_id    BIGINT        NOT NULL,
  type          VARCHAR(20)   NOT NULL COMMENT 'TOP_UP (UC147), CLICK_CHARGE (BR-31), ADJUSTMENT (UC154, Admin)',
  amount        DECIMAL(12,0) NOT NULL COMMENT '+ credit, - debit; rows are only added (BR-27)',
  balance_after DECIMAL(12,0) NOT NULL,
  topup_id      BIGINT        NULL,
  click_id      BIGINT        NULL,
  dispute_id    BIGINT        NULL,
  note          VARCHAR(500)  NULL COMMENT 'Required for an ADJUSTMENT',
  created_by    BIGINT        NULL COMMENT 'Admin of a TOP_UP / ADJUSTMENT; NULL for a click charge',
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_wallet_transactions_topup (topup_id) COMMENT 'A top-up is credited once',
  UNIQUE KEY uk_ad_wallet_transactions_click (click_id) COMMENT 'A click is charged once',
  KEY idx_ad_wallet_transactions_partner (partner_id, created_at),
  KEY idx_ad_wallet_transactions_type (type, created_at),
  CONSTRAINT fk_ad_wallet_transactions_partners  FOREIGN KEY (partner_id) REFERENCES partners (id),
  CONSTRAINT fk_ad_wallet_transactions_topups    FOREIGN KEY (topup_id)   REFERENCES ad_topups (id),
  CONSTRAINT fk_ad_wallet_transactions_clicks    FOREIGN KEY (click_id)   REFERENCES ad_clicks (id),
  CONSTRAINT fk_ad_wallet_transactions_disputes  FOREIGN KEY (dispute_id) REFERENCES ad_click_disputes (id),
  CONSTRAINT fk_ad_wallet_transactions_creator   FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_wallet_transactions_type    CHECK (type IN ('TOP_UP', 'CLICK_CHARGE', 'ADJUSTMENT')),
  CONSTRAINT chk_ad_wallet_transactions_sign    CHECK ((type = 'TOP_UP' AND amount > 0 AND topup_id IS NOT NULL) OR
                                                       (type = 'CLICK_CHARGE' AND amount < 0 AND click_id IS NOT NULL) OR
                                                       (type = 'ADJUSTMENT' AND amount <> 0 AND note IS NOT NULL)),
  CONSTRAINT chk_ad_wallet_transactions_balance CHECK (balance_after >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_daily_stats (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  campaign_id  BIGINT        NOT NULL,
  banner_id    BIGINT        NOT NULL,
  stat_date    DATE          NOT NULL,
  impressions  INT           NOT NULL DEFAULT 0 COMMENT 'Counted when the impression is recorded (UC140, UC150)',
  clicks       INT           NOT NULL DEFAULT 0,
  valid_clicks INT           NOT NULL DEFAULT 0,
  spend        DECIMAL(12,0) NOT NULL DEFAULT 0,
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_daily_stats_banner_date (banner_id, stat_date),
  KEY idx_ad_daily_stats_campaign_date (campaign_id, stat_date),
  CONSTRAINT fk_ad_daily_stats_ad_campaigns FOREIGN KEY (campaign_id) REFERENCES ad_campaigns (id),
  CONSTRAINT fk_ad_daily_stats_ad_banners   FOREIGN KEY (banner_id)   REFERENCES ad_banners (id),
  CONSTRAINT chk_ad_daily_stats_counts CHECK (impressions >= 0 AND clicks >= 0 AND valid_clicks >= 0 AND valid_clicks <= clicks AND spend >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =====================================================================
-- Rules enforced in the Spring Boot services (not by the database)
-- 1. Creating a trip also creates its ACTIVE OWNER row in trip_members (one transaction);
--    trips.owner_id always equals the user of that OWNER row (DR-05).
-- 2. Every trip action checks the actor's ACTIVE trip_members row (TripPermissionService):
--    only OWNER edits the itinerary, trip details, budgets, transports and expenses and manages
--    members (GBR-02); posts, comments, photos, polls, checklist items and group notes are
--    edited by their creator or OWNER.
-- 3. Only users with is_verified = TRUE can publish an itinerary (GBR-17); a trip is published
--    only before it starts and while trip_criteria.open_slots > 0 (DR-12).
-- 4. A trips row is an itinerary while status = DRAFT; publishing it or accepting the first
--    other member sets status = UPCOMING and it never returns to DRAFT (DR-52).
-- 5. At most one PENDING id_verifications row per user, one PENDING join_requests row per user
--    and trip (DR-14), one OPEN owner_elections row per trip (DR-41) and one OPEN
--    itinerary_reviews row per trip (DR-53).
-- 6. Join requests expire 72 hours after created_at or when the trip starts (GBR-03, DR-16,
--    JOB-02); invitations and join links after 7 days (GBR-13, DR-46).
-- 7. Owner election: 48 hours, one vote per ACTIVE member; tie -> former owner picks within
--    24 hours, otherwise the earliest-joined member; nobody voted -> earliest-joined member;
--    the former owner then becomes LEFT (GBR-11, DR-43, DR-44, JOB-07).
-- 8. Ratings only after the trip is COMPLETED, between two people who both took part (GBR-14,
--    DR-37); only COMPLETED trips can become recommended trips (GBR-15, DR-48).
-- 9. Live location is kept only while the trip is ONGOING and sharing is on; JOB-01 turns it
--    off when the trip is COMPLETED (GBR-12, DR-47).
-- 10. ID card and portrait photos are deleted after the Admin decision; set both paths to NULL
--     (GBR-17).
-- 11. Poll voters, expense payers / shares, suggestion authors, review voters, settlement
--     debtors / creditors, checklist assignees and vote candidates must belong to the same trip –
--     foreign keys alone cannot check this (DR-21, DR-34, DR-42, DR-49).
-- 12. Group review (GBR-22): only an itinerary without Error-level issues can be submitted
--     (GBR-04). CONFIRMED when more than half of the ACTIVE members other than the owner approve,
--     or when deadline_at passes without a change request; CHANGES_REQUESTED when the deadline
--     passes with a change request. Any edit by the owner while OPEN sets the row to SUPERSEDED;
--     editing a CONFIRMED itinerary needs a new review.
-- 13. Settlement (GBR-23): balance = paid expenses - shares - confirmed settlements sent
--     + confirmed settlements received; the suggested transfers are computed, not stored. Only
--     the creditor confirms (DR-49). Expenses recorded before a CONFIRMED settlement cannot be
--     edited or deleted.
-- 14. Match score (GBR-21) is computed from travel_profiles and trip_criteria when a trip is
--     viewed; join_requests.match_score keeps the value at the moment the request was sent.
-- 15. The phone number, date of birth and past trips are shown on a profile only as allowed by
--     user_settings (UC014, UC019); date_of_birth must not be in the future.
-- 16. Accounts are never deleted (UC016, DR-54). DEACTIVATED: the profile is hidden, the user
--     cannot be invited or found, and signing in again offers to reactivate (status back to
--     ACTIVE). The owner of a trip that is not COMPLETED must hand it over first (GBR-11).
--     A LOCKED account can only be unlocked by the Admin (GBR-06).
-- 17. budget_items are the Trip Owner's plan per category (UC102); their total is shown next to trips.budget
--     (not copied into it, the budget range per person stays the source) and each category is compared with
--     the sum of expenses.amount of the same category (UC097).
-- 18. Feasibility (GBR-01): every change of the itinerary inserts a feasibility_checks row and
--     copies its time and issues to trips.feasibility_checked_at / feasibility_warnings.
-- 19. Places (GBR-04): the AI may only use places from the candidate list built from places
--     (source PLACE_DB, searched in Qdrant) and the Places API; every place used by an activity
--     or a suggestion is first saved in places, and activities.place_id holds its
--     google_place_id. Opening hours are refreshed when an itinerary is checked.
-- 20. The itinerary and expenses of a COMPLETED trip cannot be changed (DR-24); a published
--     trip shows only its itinerary and companion criteria (DR-13).
-- 21. Partners and wallet (BR-26, BR-27): only an ID-verified Traveler (users.is_verified)
--     registers a partner profile; partners.wallet_balance always equals the sum of its
--     ad_wallet_transactions and is changed only together with a new transaction row, under a
--     row lock of the partner (SELECT ... FOR UPDATE). Rows are never updated or deleted.
-- 22. Top-up (BR-28): approving credits received_amount, sets approved_reference (unique) and
--     adds one TOP_UP transaction; a bank code already approved cannot be approved again (MSG107).
-- 23. Display (BR-30): a banner is shown when partner and campaign are ACTIVE, the banner is
--     APPROVED, today is within the dates, the wallet holds one click and spent today / total plus
--     one click stay within the budgets; per position and province (nationwide apart) only the 5
--     earliest activated eligible campaigns are shown; least recently shown banner first. Every
--     shown banner gets an ad_impressions row and a signed token valid 30 minutes.
-- 24. Click (BR-31): one transaction locks the partner row, checks the rules of BR-31 again,
--     inserts ad_clicks and, when valid, the CLICK_CHARGE transaction, the wallet debit, the
--     campaign spending and ad_daily_stats. The visitor is always redirected to target_url.
-- 25. Partner documents (BR-34): tax_code and licence_path are required at registration and the
--     profile starts PENDING; the Admin approves (reviewed_by, reviewed_at) or rejects with
--     reject_reason. Only APPROVED partners create top-ups and campaigns. Changing tax_code or
--     licence_path, or saving a REJECTED profile, sets PENDING again; ACTIVE campaigns keep running.
-- 26. AI coins (BR-36, BR-37): a wallet is created with 30 coins the first time it is read;
--     ai_wallets.balance always equals SUM(ai_coin_transactions.amount) of the user. An AI action
--     needs enough coins before the model is called and is charged only after it succeeded (a
--     failed call or the rule-based fallback plan costs nothing). Every credit or debit has a unique
--     idempotency_key, so a check-in, reward or charge is written at most once.
-- 27. Rounds with closing the books (UC165 - UC167, BR-42, BR-43): only the Trip Owner closes the
--     open round (expenses.split_id IS NULL), which needs at least one expense; the expenses get
--     the new expense_splits.id and can no longer be edited or deleted. Balances and suggested
--     transfers still add up every round, so an unpaid debt carries over to the next round. A member
--     may report an open expense as wrong to the Trip Owner (UC166); it changes no data.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Reference data
-- ---------------------------------------------------------------------

-- Violation categories shown in the report form (UC025, UC129 – UC132)
INSERT INTO report_categories (name, description) VALUES
  ('Quảng cáo rác',          'Đăng lặp lại hoặc quảng cáo không mong muốn'),
  ('Lừa đảo',                'Tìm cách lấy tiền hoặc thông tin cá nhân của người khác'),
  ('Quấy rối',               'Xúc phạm, đe dọa hoặc cư xử thô bạo với người khác'),
  ('Nội dung không phù hợp', 'Nội dung phản cảm, bạo lực hoặc khiêu dâm'),
  ('Thông tin sai sự thật',  'Thông tin chuyến đi hoặc hồ sơ sai hoặc gây hiểu nhầm'),
  ('Khác',                   'Vi phạm khác, người báo cáo tự mô tả');

-- Initial advertising prices (UC135, UC144)
INSERT INTO ad_prices (placement, cpc_price, effective_from) VALUES
  ('HOME',     2000, '2026-10-01'),
  ('PROVINCE', 1500, '2026-10-01');
