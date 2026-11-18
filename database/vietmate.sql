-- =====================================================================
-- VietMate – full database script (MySQL 8.0.16+)
-- HOW TO USE: open this file in MySQL Workbench and run it all
-- (Ctrl + Shift + Enter). It creates the database `vietmate` if needed,
-- DROPS all VietMate tables and creates them again with the reference
-- data. Re-run it whenever the script changes – existing data is lost,
-- so use it on development databases only.
--
-- Source: SRS (Report 3) I.3 conceptual ERD (30 entities), 3.2 entity
--         descriptions, 3.3 DR-01 – DR-55, V.1 GBR-01 – GBR-23, the 150
--         use cases UC001 – UC150 (FE-01 – FE-09); banner rules from the
--         banner analysis agreed on 23/10/2026; SDD (Report 4) I.3 conventions.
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
--   EXPENSE            expenses, expense_shares   SETTLEMENT       settlements
--   MESSAGE            messages                   POST             posts
--   COMMENT            comments                   PHOTO            photos
--   GROUP NOTE         group_notes                POLL             polls, poll_options, poll_votes
--   CHECKLIST ITEM     checklist_items            ACTIVITY SUGGESTION activity_suggestions
--   PARTNER            partners                   AD BANNER        ad_banners, ad_prices,
--                                                                   ad_clicks, ad_daily_stats
--   AD STATEMENT       ad_statements              AD PAYMENT       ad_payments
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
DROP TABLE IF EXISTS ad_statements;
DROP TABLE IF EXISTS ad_payments;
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
  id_card_image_path  VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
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
  activity_type  VARCHAR(20)   NOT NULL DEFAULT 'PLACE' COMMENT 'PLACE (from places) or CUSTOM (UC032); how to get there is in transports',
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
  CONSTRAINT chk_activities_type  CHECK (activity_type IN ('PLACE', 'CUSTOM')),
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

CREATE TABLE photos (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id     BIGINT       NOT NULL COMMENT 'Every photo belongs to the group album of its trip (UC088 – UC090)',
  uploaded_by BIGINT       NOT NULL,
  post_id     BIGINT       NULL COMMENT 'Set when the photo was attached to a post (UC082)',
  file_path   VARCHAR(255) NOT NULL,
  caption     VARCHAR(300) NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_photos_trip_time (trip_id, created_at),
  KEY idx_photos_post (post_id),
  CONSTRAINT fk_photos_trips FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_photos_users FOREIGN KEY (uploaded_by) REFERENCES users (id),
  CONSTRAINT fk_photos_posts FOREIGN KEY (post_id)     REFERENCES posts (id) ON DELETE CASCADE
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

CREATE TABLE expenses (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT        NOT NULL,
  payer_id     BIGINT        NOT NULL COMMENT 'Member who paid (DR-21)',
  description  VARCHAR(255)  NOT NULL,
  amount       DECIMAL(12,0) NOT NULL,
  category     VARCHAR(20)   NOT NULL DEFAULT 'OTHER' COMMENT 'Same categories as budget_items (DR-55)',
  split_type   VARCHAR(20)   NOT NULL DEFAULT 'EQUAL' COMMENT 'EQUAL: remainder goes to the payer (DR-23)',
  expense_date DATE          NOT NULL,
  created_by   BIGINT        NULL COMMENT 'Trip Owner who recorded it (UC114, GBR-02)',
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_expenses_trip_date (trip_id, expense_date),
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
  trip_id     BIGINT       NOT NULL COMMENT 'COMPLETED trip shared by its owner (UC117, GBR-15, DR-48)',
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
-- MODULE advertising – owner: Bắc (FE-09, BF-05, UC133 – UC150)
-- Prices agreed on 23/10/2026: fixed fee 300,000 VND per 30-day cycle for each side of
-- the home page, CPC 2,000 VND per valid click, payment due 7 days after the cycle
-- closes, CPC cap per cycle set by the partner (at least 100,000 VND), at most 5 running
-- banners per side.
-- ---------------------------------------------------------------------

CREATE TABLE partners (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  user_id       BIGINT       NOT NULL COMMENT 'Traveler who registered as a partner (UC133)',
  business_name VARCHAR(150) NOT NULL,
  business_type VARCHAR(30)  NOT NULL COMMENT 'e.g. HOTEL, RESTAURANT, TOUR, TRANSPORT, SHOP, OTHER',
  address       VARCHAR(300) NULL,
  phone_number  VARCHAR(20)  NOT NULL,
  contact_email VARCHAR(100) NOT NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'BLOCKED while a statement is OVERDUE: no new banners (BF-05 step 9)',
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_partners_user (user_id) COMMENT 'At most one partner profile per user',
  CONSTRAINT fk_partners_users FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT chk_partners_type   CHECK (business_type IN ('HOTEL', 'RESTAURANT', 'TOUR', 'TRANSPORT', 'SHOP', 'OTHER')),
  CONSTRAINT chk_partners_status CHECK (status IN ('ACTIVE', 'BLOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_prices (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  placement           VARCHAR(20)   NOT NULL COMMENT 'LEFT or RIGHT side of the home page',
  fixed_fee_per_cycle DECIMAL(12,0) NOT NULL COMMENT 'Charged in full for every 30-day cycle, no proration',
  cpc_price           DECIMAL(12,0) NOT NULL COMMENT 'Price per valid click',
  effective_from      DATE          NOT NULL COMMENT 'Old prices are kept (UC144); a banner keeps the price valid when it was approved',
  created_by          BIGINT        NULL COMMENT 'Admin who set the price; NULL for the initial prices',
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_prices_placement_from (placement, effective_from),
  CONSTRAINT fk_ad_prices_users FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_prices_placement CHECK (placement IN ('LEFT', 'RIGHT')),
  CONSTRAINT chk_ad_prices_amounts   CHECK (fixed_fee_per_cycle >= 0 AND cpc_price >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_banners (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  partner_id          BIGINT        NOT NULL,
  placement           VARCHAR(20)   NOT NULL,
  target_province     VARCHAR(100)  NULL COMMENT 'Province / city chosen by the partner (UC136): shown only on the trip, place and itinerary pages of it; NULL = nationwide. At most 5 RUNNING banners per side in one province / city, nationwide counted apart (UC145)',
  title               VARCHAR(100)  NOT NULL,
  image_path          VARCHAR(255)  NOT NULL,
  target_url          VARCHAR(500)  NOT NULL,
  cpc_cap_per_cycle   DECIMAL(12,0) NOT NULL COMMENT 'Set by the partner, at least 100,000 VND (UC136); the banner is hidden for the rest of the cycle when reached',
  fixed_fee           DECIMAL(12,0) NULL COMMENT 'Price snapshot taken at approval (UC145); used by every cycle',
  cpc_price           DECIMAL(12,0) NULL COMMENT 'Price snapshot taken at approval',
  status              VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING -> RUNNING (UC145) or REJECTED (UC146); PAUSED / resumed (UC149); CANCELLED (UC139); ENDED for an overdue statement',
  terms_accepted_at   DATETIME      NOT NULL COMMENT 'Payment terms accepted when submitting (UC136)',
  reviewed_by         BIGINT        NULL,
  reviewed_at         DATETIME      NULL,
  reject_reason       VARCHAR(500)  NULL,
  approved_at         DATETIME      NULL COMMENT 'The first 30-day cycle starts here',
  ended_at            DATETIME      NULL COMMENT 'Cancelled or ended',
  has_pending_change  BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'An edit of a running banner waits for review; the old content keeps running (UC138)',
  pending_title       VARCHAR(100)  NULL,
  pending_image_path  VARCHAR(255)  NULL,
  pending_target_url  VARCHAR(500)  NULL,
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_banners_partner_status (partner_id, status),
  KEY idx_ad_banners_placement_status (placement, status),
  KEY idx_ad_banners_province_status (target_province, status),
  CONSTRAINT fk_ad_banners_partners FOREIGN KEY (partner_id)  REFERENCES partners (id),
  CONSTRAINT fk_ad_banners_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_banners_placement CHECK (placement IN ('LEFT', 'RIGHT')),
  CONSTRAINT chk_ad_banners_cap       CHECK (cpc_cap_per_cycle >= 100000),
  CONSTRAINT chk_ad_banners_prices    CHECK ((fixed_fee IS NULL OR fixed_fee >= 0) AND (cpc_price IS NULL OR cpc_price >= 0)),
  CONSTRAINT chk_ad_banners_status    CHECK (status IN ('PENDING', 'RUNNING', 'REJECTED', 'PAUSED', 'CANCELLED', 'ENDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_statements (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  banner_id      BIGINT        NOT NULL,
  cycle_no       INT           NOT NULL COMMENT '1, 2, 3 … ; each cycle is exactly 30 days, [cycle_start, cycle_end)',
  cycle_start    DATETIME      NOT NULL,
  cycle_end      DATETIME      NOT NULL COMMENT 'Earlier when the banner is cancelled or ended during the cycle',
  fixed_fee      DECIMAL(12,0) NOT NULL,
  valid_clicks   INT           NOT NULL DEFAULT 0,
  cpc_amount     DECIMAL(12,0) NOT NULL DEFAULT 0 COMMENT 'valid_clicks x cpc_price, at most the CPC cap',
  total_amount   DECIMAL(12,0) NOT NULL DEFAULT 0 COMMENT 'fixed_fee + cpc_amount (UC141)',
  cap_reached_at DATETIME      NULL COMMENT 'The banner is hidden from this moment until the cycle ends',
  due_at         DATETIME      NULL COMMENT 'Cycle closed + 7 days',
  status         VARCHAR(20)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN = running cycle (UC140); UNPAID when the cycle closes -> PAID (UC147) or OVERDUE',
  paid_at        DATETIME      NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_statements_banner_cycle (banner_id, cycle_no) COMMENT 'One per banner and cycle',
  KEY idx_ad_statements_status_due (status, due_at),
  CONSTRAINT fk_ad_statements_ad_banners FOREIGN KEY (banner_id) REFERENCES ad_banners (id),
  CONSTRAINT chk_ad_statements_cycle   CHECK (cycle_no >= 1 AND cycle_end > cycle_start),
  CONSTRAINT chk_ad_statements_amounts CHECK (fixed_fee >= 0 AND valid_clicks >= 0 AND cpc_amount >= 0 AND total_amount = fixed_fee + cpc_amount),
  CONSTRAINT chk_ad_statements_status  CHECK (status IN ('OPEN', 'UNPAID', 'PAID', 'OVERDUE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_payments (
  id                 BIGINT        NOT NULL AUTO_INCREMENT,
  statement_id       BIGINT        NOT NULL COMMENT 'UC142',
  amount             DECIMAL(12,0) NOT NULL COMMENT 'Must equal the statement total',
  bank_reference     VARCHAR(50)   NOT NULL COMMENT 'Bank transaction code; unique',
  transferred_at     DATETIME      NOT NULL,
  receipt_image_path VARCHAR(255)  NULL,
  status             VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'APPROVED (UC147) or REJECTED with a reason (UC148)',
  reject_reason      VARCHAR(500)  NULL,
  reviewed_by        BIGINT        NULL,
  reviewed_at        DATETIME      NULL,
  created_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_payments_bank_reference (bank_reference),
  KEY idx_ad_payments_statement (statement_id),
  KEY idx_ad_payments_status (status, created_at),
  CONSTRAINT fk_ad_payments_ad_statements FOREIGN KEY (statement_id) REFERENCES ad_statements (id),
  CONSTRAINT fk_ad_payments_reviewer      FOREIGN KEY (reviewed_by)  REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_ad_payments_amount CHECK (amount > 0),
  CONSTRAINT chk_ad_payments_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT chk_ad_payments_reason CHECK (status <> 'REJECTED' OR reject_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_clicks (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  banner_id      BIGINT      NOT NULL,
  statement_id   BIGINT      NULL COMMENT 'Cycle in which the click happened',
  session_hash   CHAR(64)    NOT NULL COMMENT 'SHA-256 of the session id; no personal data',
  clicked_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_valid       BOOLEAN     NOT NULL,
  invalid_reason VARCHAR(20) NULL,
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_ad_clicks_banner_session (banner_id, session_hash, clicked_at),
  KEY idx_ad_clicks_statement (statement_id, is_valid),
  CONSTRAINT fk_ad_clicks_ad_banners    FOREIGN KEY (banner_id)    REFERENCES ad_banners (id),
  CONSTRAINT fk_ad_clicks_ad_statements FOREIGN KEY (statement_id) REFERENCES ad_statements (id),
  CONSTRAINT chk_ad_clicks_reason CHECK ((is_valid = TRUE AND invalid_reason IS NULL) OR
                                         (is_valid = FALSE AND invalid_reason IN ('NO_IMPRESSION', 'DUPLICATE', 'OWN_CLICK', 'CAP_REACHED', 'NOT_RUNNING')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE ad_daily_stats (
  id           BIGINT   NOT NULL AUTO_INCREMENT,
  banner_id    BIGINT   NOT NULL,
  stat_date    DATE     NOT NULL,
  impressions  INT      NOT NULL DEFAULT 0 COMMENT 'Impressions are only counted per day (UC140, UC150)',
  clicks       INT      NOT NULL DEFAULT 0,
  valid_clicks INT      NOT NULL DEFAULT 0,
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ad_daily_stats_banner_date (banner_id, stat_date),
  CONSTRAINT fk_ad_daily_stats_ad_banners FOREIGN KEY (banner_id) REFERENCES ad_banners (id),
  CONSTRAINT chk_ad_daily_stats_counts CHECK (impressions >= 0 AND clicks >= 0 AND valid_clicks >= 0 AND valid_clicks <= clicks)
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
-- 17. When a trip has budget_items, trips.budget is their total; the expense page shows planned
--     vs actual per category (sum of expenses.amount with the same category) (UC097, UC102).
-- 18. Feasibility (GBR-01): every change of the itinerary inserts a feasibility_checks row and
--     copies its time and issues to trips.feasibility_checked_at / feasibility_warnings.
-- 19. Places (GBR-04): the AI may only use places from the candidate list built from places
--     (source PLACE_DB, searched in Qdrant) and the Places API; every place used by an activity
--     or a suggestion is first saved in places, and activities.place_id holds its
--     google_place_id. Opening hours are refreshed when an itinerary is checked.
-- 20. The itinerary and expenses of a COMPLETED trip cannot be changed (DR-24); a published
--     trip shows only its itinerary and companion criteria (DR-13).
-- 21. Banners (BF-05): a partner with status BLOCKED cannot submit banners; the Admin approves a
--     banner only while fewer than 5 RUNNING banners use its placement; approval copies the
--     ad_prices row valid on that date into fixed_fee / cpc_price and opens cycle 1 (OPEN
--     ad_statements row). Each page load shows one random RUNNING banner per side whose
--     current cycle has no cap_reached_at.
-- 22. Valid click: there was an impression of that banner in the same session in the previous
--     30 minutes, no counted click of the same session and banner in the last 30 minutes, the
--     clicker is not the partner or an Admin, the banner is RUNNING and the cap is not reached.
-- 23. Cycle close (job, every hour): the OPEN statement gets its final totals, status UNPAID and
--     due_at = cycle_end + 7 days; if the banner is still RUNNING or PAUSED the next cycle opens.
--     Cancelling (UC139) closes the cycle at once with the full fixed fee. An APPROVED payment
--     makes the statement PAID. After due_at an UNPAID statement becomes OVERDUE: all RUNNING
--     banners of the partner become ENDED (their open cycles are closed) and the partner becomes
--     BLOCKED until every statement is PAID.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Reference data
-- ---------------------------------------------------------------------

-- Violation categories shown in the report form (UC025, UC129 – UC132)
INSERT INTO report_categories (name, description) VALUES
  ('Spam',                  'Repeated or unwanted advertising content'),
  ('Scam',                  'Attempts to cheat other users out of money or personal data'),
  ('Harassment',            'Insults, threats or abusive behaviour towards other users'),
  ('Inappropriate content', 'Offensive, violent or sexual content'),
  ('Fake information',      'False or misleading trip or profile information'),
  ('Other',                 'Any other violation, described by the reporter');

-- Initial advertising prices (UC135, UC144)
INSERT INTO ad_prices (placement, fixed_fee_per_cycle, cpc_price, effective_from) VALUES
  ('LEFT',  300000, 2000, '2026-10-01'),
  ('RIGHT', 300000, 2000, '2026-10-01');
