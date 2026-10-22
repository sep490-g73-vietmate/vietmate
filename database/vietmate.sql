-- =====================================================================
-- VietMate – full database script (MySQL 8.0.16+)
-- HOW TO USE: open this file in MySQL Workbench and run it all
-- (Ctrl + Shift + Enter). It creates the database `vietmate` if needed,
-- DROPS all VietMate tables and creates them again with the reference
-- data. Re-run it whenever the script changes – existing data is lost,
-- so use it on development databases only.
--
-- Source: SRS (Report 3) I.3 ERD, entity descriptions, GBR / DR rules;
--         SDD (Report 4) I.3 database conventions.
-- Conventions: tables snake_case plural; PK `id`; FK `<table>_id`;
-- status / type columns VARCHAR(20) + CHECK; money DECIMAL(12,0) VND;
-- every table has created_at / updated_at; uk_ / idx_ / fk_ names.
-- Rules that a database cannot enforce are listed at the end.
-- =====================================================================

SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS vietmate CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE vietmate;

-- ---------------------------------------------------------------------
-- Drop old tables (any order: foreign key checks are off). Add new tables here too.
-- friendships, booking_files, invite_suggestions, reminders and
-- recommended_feedbacks are no longer created; they stay in this list only so that
-- databases built from older versions of the script are cleaned.
-- ---------------------------------------------------------------------
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS users;
DROP TABLE IF EXISTS travel_profiles;
DROP TABLE IF EXISTS auth_tokens;
DROP TABLE IF EXISTS user_settings;
DROP TABLE IF EXISTS friendships;
DROP TABLE IF EXISTS account_verifications;
DROP TABLE IF EXISTS trips;
DROP TABLE IF EXISTS itinerary_days;
DROP TABLE IF EXISTS activities;
DROP TABLE IF EXISTS budget_items;
DROP TABLE IF EXISTS booking_files;
DROP TABLE IF EXISTS transports;
DROP TABLE IF EXISTS reminders;
DROP TABLE IF EXISTS trip_members;
DROP TABLE IF EXISTS invitations;
DROP TABLE IF EXISTS invite_suggestions;
DROP TABLE IF EXISTS owner_transfers;
DROP TABLE IF EXISTS owner_transfer_votes;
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
DROP TABLE IF EXISTS settlement_payments;
DROP TABLE IF EXISTS companion_reviews;
DROP TABLE IF EXISTS recommended_trips;
DROP TABLE IF EXISTS recommended_feedbacks;
DROP TABLE IF EXISTS notifications;
DROP TABLE IF EXISTS report_categories;
DROP TABLE IF EXISTS violation_reports;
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
  phone_number       VARCHAR(20)  NULL COMMENT 'Shown on the profile (UC08) as allowed by user_settings.profile_visibility; not verified',
  password_hash      VARCHAR(60)  NOT NULL COMMENT 'BCrypt hash',
  avatar_url         VARCHAR(255) NULL,
  role               VARCHAR(20)  NOT NULL DEFAULT 'TRAVELER',
  status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'DEACTIVATED by the user (UC05); LOCKED by the Admin (UC50, GBR-06)',
  deactivated_at     DATETIME     NULL COMMENT 'When the user deactivated the account; NULL again after reactivation',
  email_verified     BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE after the email code is entered (UC01)',
  is_verified        BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'Account verified by the Admin (UC51); needed to publish a trip (GBR-17)',
  failed_login_count INT          NOT NULL DEFAULT 0,
  lock_until         DATETIME     NULL COMMENT 'Sign-in blocked until this time after 5 failed attempts',
  last_login_at      DATETIME     NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_email (email),
  UNIQUE KEY uk_users_username (username),
  CONSTRAINT chk_users_role   CHECK (role IN ('TRAVELER', 'ADMIN')),
  CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'DEACTIVATED', 'LOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE travel_profiles (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  user_id      BIGINT       NOT NULL,
  date_of_birth DATE        NULL COMMENT 'The age is computed from it, so it never needs updating',
  age          TINYINT      NULL COMMENT 'Deprecated: kept until the profile pages use date_of_birth, then dropped',
  gender       VARCHAR(20)  NULL,
  special_needs VARCHAR(300) NULL COMMENT 'e.g. travels with small children or elderly people; given to the AI (UC14)',
  interests    VARCHAR(500) NULL COMMENT 'Comma-separated interest codes',
  budget_level VARCHAR(20)  NULL COMMENT 'Shown on the profile (UC05, UC08)',
  budget       DECIMAL(12,0) NULL COMMENT 'Usual budget per person per trip, VND; used by the match score (GBR-21)',
  travel_style VARCHAR(20)  NULL,
  bio          VARCHAR(500) NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_travel_profiles_user (user_id),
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
  type            VARCHAR(20) NOT NULL,
  token_hash      CHAR(64)    NOT NULL COMMENT 'SHA-256 of the code or link token, never the raw value',
  failed_attempts INT         NOT NULL DEFAULT 0 COMMENT 'Wrong code entries (max 5)',
  expires_at      DATETIME    NOT NULL,
  used_at         DATETIME    NULL,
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
  id                 BIGINT      NOT NULL AUTO_INCREMENT,
  user_id            BIGINT      NOT NULL,
  profile_visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
  invite_permission  VARCHAR(20) NOT NULL DEFAULT 'EVERYONE' COMMENT 'Who may invite the user to a trip (UC05)',
  notify_in_app      BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_email       BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_trip        BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_invitation  BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_message     BOOLEAN     NOT NULL DEFAULT TRUE,
  notify_expense     BOOLEAN     NOT NULL DEFAULT TRUE,
  created_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_settings_user (user_id),
  CONSTRAINT fk_user_settings_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_user_settings_visibility CHECK (profile_visibility IN ('PUBLIC', 'TRIP_MEMBERS', 'PRIVATE')),
  CONSTRAINT chk_user_settings_invite     CHECK (invite_permission IN ('EVERYONE', 'TRIP_MEMBERS', 'NOBODY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE account_verifications (
  id                  BIGINT       NOT NULL AUTO_INCREMENT,
  user_id             BIGINT       NOT NULL,
  id_card_image_path  VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
  portrait_image_path VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
  status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  reviewed_by         BIGINT       NULL COMMENT 'Admin who decided (UC51)',
  reject_reason       VARCHAR(500) NULL,
  reviewed_at         DATETIME     NULL,
  created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_account_verifications_status (status, created_at),
  KEY idx_account_verifications_user (user_id),
  CONSTRAINT fk_account_verifications_users    FOREIGN KEY (user_id)     REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_account_verifications_reviewer FOREIGN KEY (reviewed_by) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_account_verifications_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE itinerary – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE trips (
  id                     BIGINT       NOT NULL AUTO_INCREMENT,
  owner_id               BIGINT       NOT NULL COMMENT 'Current Trip Owner; kept equal to the OWNER row in trip_members',
  title                  VARCHAR(150) NOT NULL,
  description            VARCHAR(1000) NULL COMMENT 'Trip information edited by the Trip Owner (UC41)',
  destination            VARCHAR(150) NOT NULL,
  start_date             DATE         NOT NULL,
  end_date               DATE         NOT NULL,
  budget                 DECIMAL(12,0) NULL,
  party_size             TINYINT      NOT NULL DEFAULT 1,
  interests              VARCHAR(500) NULL,
  travel_style           VARCHAR(20)  NULL,
  status                 VARCHAR(20)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT = itinerary (private plan of its owner); it becomes a trip (UPCOMING) when published or when another member joins; UPCOMING -> ONGOING -> COMPLETED (JOB-01)',
  is_published           BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'Publish / unpublish (UC18); switched off by JOB-04',
  published_at           DATETIME     NULL,
  share_token_hash       CHAR(64)     NULL COMMENT 'View-only link (UC19), SHA-256',
  feasibility_checked_at DATETIME     NULL COMMENT 'Last feasibility check by the system (UC16, GBR-01)',
  feasibility_warnings   TEXT         NULL COMMENT 'JSON array of the warnings of the last check',
  created_at             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at             DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trips_share_token (share_token_hash),
  KEY idx_trips_owner (owner_id),
  KEY idx_trips_public (is_published, status, start_date),
  CONSTRAINT fk_trips_users FOREIGN KEY (owner_id) REFERENCES users (id),
  CONSTRAINT chk_trips_dates      CHECK (end_date >= start_date),
  CONSTRAINT chk_trips_budget     CHECK (budget IS NULL OR budget >= 0),
  CONSTRAINT chk_trips_party_size CHECK (party_size >= 1),
  CONSTRAINT chk_trips_style      CHECK (travel_style IS NULL OR travel_style IN ('RELAXED', 'BALANCED', 'ADVENTUROUS')),
  CONSTRAINT chk_trips_status     CHECK (status IN ('DRAFT', 'UPCOMING', 'ONGOING', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE itinerary_days (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  day_number SMALLINT     NOT NULL,
  date       DATE         NOT NULL,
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
  sequence       SMALLINT      NOT NULL COMMENT 'Order in the day; not unique so that reordering (UC12) can swap rows',
  activity_type  VARCHAR(20)   NOT NULL DEFAULT 'PLACE' COMMENT 'PLACE (Google) or CUSTOM (UC12); how to get there is in transports',
  place_id       VARCHAR(255)  NULL COMMENT 'Google Places ID; NULL for custom places',
  place_name     VARCHAR(200)  NOT NULL,
  address        VARCHAR(300)  NULL,
  latitude       DECIMAL(10,7) NULL,
  longitude      DECIMAL(10,7) NULL,
  start_time     TIME          NULL,
  end_time       TIME          NULL,
  estimated_cost DECIMAL(12,0) NOT NULL DEFAULT 0,
  details        VARCHAR(500)  NULL COMMENT 'Note or custom address',
  reason         VARCHAR(500)  NULL COMMENT 'Why the AI chose this place (UC14)',
  locked         BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'Kept when the AI remakes its part (UC15, DR-10)',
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
  category       VARCHAR(20)   NOT NULL COMMENT 'Planned budget per category (UC41); compared with expenses of the same category (UC39)',
  planned_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_budget_items_trip_category (trip_id, category),
  CONSTRAINT fk_budget_items_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT chk_budget_items_category CHECK (category IN ('FOOD', 'TRANSPORT', 'ACCOMMODATION', 'TICKET', 'OTHER')),
  CONSTRAINT chk_budget_items_amount   CHECK (planned_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE transports (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  activity_id        BIGINT       NOT NULL COMMENT 'How the group gets to this activity (UC13)',
  vehicle_type       VARCHAR(20)  NOT NULL,
  departure_time     DATETIME     NULL,
  arrival_time       DATETIME     NULL,
  vehicle_photo_path VARCHAR(255) NULL COMMENT 'Relative path in file storage, at most 5 MB',
  receipt_path       VARCHAR(255) NULL COMMENT 'Booking receipt or ticket (image or PDF), at most 5 MB',
  note               VARCHAR(500) NULL COMMENT 'e.g. flight or train number, seat',
  created_by         BIGINT       NOT NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_transports_activity (activity_id),
  CONSTRAINT fk_transports_activities FOREIGN KEY (activity_id) REFERENCES activities (id) ON DELETE CASCADE,
  CONSTRAINT fk_transports_users      FOREIGN KEY (created_by)  REFERENCES users (id),
  CONSTRAINT chk_transports_vehicle CHECK (vehicle_type IN ('PLANE', 'TRAIN', 'COACH', 'CAR', 'MOTORBIKE', 'BOAT', 'OTHER')),
  CONSTRAINT chk_transports_time    CHECK (departure_time IS NULL OR arrival_time IS NULL OR arrival_time >= departure_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE member – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE trip_members (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT      NOT NULL,
  user_id    BIGINT      NOT NULL,
  role       VARCHAR(20) NOT NULL DEFAULT 'MEMBER' COMMENT 'OWNER or MEMBER (GBR-02)',
  status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  joined_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  left_at    DATETIME    NULL,
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trip_members_trip_user (trip_id, user_id) COMMENT 'Rejoining reactivates the same row',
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
  type          VARCHAR(20)  NOT NULL COMMENT 'USER (by username), EMAIL or LINK (UC43)',
  invitee_id    BIGINT       NULL COMMENT 'NULL for join links and not-yet-registered emails',
  invitee_email VARCHAR(100) NULL,
  message       VARCHAR(500) NULL COMMENT 'Optional note from the inviter (UC43)',
  token_hash    CHAR(64)     NULL COMMENT 'SHA-256 of the email / link token',
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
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
  CONSTRAINT chk_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED')),
  CONSTRAINT chk_invitations_target CHECK (
    (type = 'USER'  AND invitee_id IS NOT NULL) OR
    (type = 'EMAIL' AND invitee_email IS NOT NULL AND token_hash IS NOT NULL) OR
    (type = 'LINK'  AND token_hash IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE owner_transfers (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id         BIGINT      NOT NULL,
  old_owner_id    BIGINT      NOT NULL,
  new_owner_id    BIGINT      NULL,
  status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  method          VARCHAR(20) NULL COMMENT 'How the new owner was chosen (GBR-11); set when COMPLETED',
  started_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  deadline_at     DATETIME    NOT NULL COMMENT 'started_at + 48 hours (GBR-11)',
  tie_deadline_at DATETIME    NULL COMMENT 'On a tie the former owner picks within 24 hours (GBR-11)',
  resolved_at     DATETIME    NULL,
  created_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_owner_transfers_trip_status (trip_id, status),
  KEY idx_owner_transfers_due (status, deadline_at),
  CONSTRAINT fk_owner_transfers_trips     FOREIGN KEY (trip_id)      REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_transfers_old_owner FOREIGN KEY (old_owner_id) REFERENCES users (id),
  CONSTRAINT fk_owner_transfers_new_owner FOREIGN KEY (new_owner_id) REFERENCES users (id),
  CONSTRAINT chk_owner_transfers_status CHECK (status IN ('PENDING', 'COMPLETED', 'CANCELLED')),
  CONSTRAINT chk_owner_transfers_method CHECK (method IS NULL OR method IN ('VOTE', 'TIE_PICK', 'EARLIEST_MEMBER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE owner_transfer_votes (
  id                       BIGINT   NOT NULL AUTO_INCREMENT,
  transfer_id              BIGINT   NOT NULL,
  voter_id                 BIGINT   NOT NULL,
  candidate_trip_member_id BIGINT   NOT NULL,
  created_at               DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at               DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_owner_transfer_votes_voter (transfer_id, voter_id),
  KEY idx_owner_transfer_votes_candidate (candidate_trip_member_id),
  CONSTRAINT fk_owner_transfer_votes_owner_transfers FOREIGN KEY (transfer_id)              REFERENCES owner_transfers (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_transfer_votes_users           FOREIGN KEY (voter_id)                 REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_owner_transfer_votes_trip_members    FOREIGN KEY (candidate_trip_member_id) REFERENCES trip_members (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE trip_criteria (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT       NOT NULL,
  min_age      TINYINT      NULL,
  max_age      TINYINT      NULL,
  gender       VARCHAR(20)  NOT NULL DEFAULT 'ANY',
  min_budget   DECIMAL(12,0) NULL COMMENT 'Budget range per person, VND (GBR-21)',
  max_budget   DECIMAL(12,0) NULL,
  interests    VARCHAR(500) NULL,
  travel_style VARCHAR(20)  NULL,
  open_slots   TINYINT      NOT NULL DEFAULT 1 COMMENT 'Decreases when a join request is accepted',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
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
  version      INT         NOT NULL COMMENT '1, 2, 3 … each time the Trip Owner submits the itinerary (UC42)',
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
  voter_id   BIGINT       NOT NULL COMMENT 'ACTIVE member of the trip, not the Trip Owner (UC25)',
  decision   VARCHAR(20)  NOT NULL,
  reason     VARCHAR(500) NULL COMMENT 'Required when changes are requested',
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
  type          VARCHAR(20)  NOT NULL DEFAULT 'REQUEST' COMMENT 'REQUEST = sent by the user (UC21); SUGGESTION = suggested by a member (UC28); both decided in UC44',
  suggested_by  BIGINT       NULL COMMENT 'Trip Member who made the suggestion',
  message       VARCHAR(500) NULL,
  match_score   DECIMAL(5,2) NULL COMMENT 'Match % when the request was sent (GBR-21)',
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  invitation_id BIGINT       NULL COMMENT 'Invitation sent when a suggestion is approved (GBR-18)',
  responded_at  DATETIME     NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Expires 72 hours later (GBR-03, JOB-02)',
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_join_requests_trip_status (trip_id, status),
  KEY idx_join_requests_user_status (user_id, status),
  KEY idx_join_requests_pending (status, created_at),
  CONSTRAINT fk_join_requests_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_join_requests_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_join_requests_suggester   FOREIGN KEY (suggested_by)  REFERENCES users (id),
  CONSTRAINT fk_join_requests_invitations FOREIGN KEY (invitation_id) REFERENCES invitations (id) ON DELETE SET NULL,
  CONSTRAINT chk_join_requests_type   CHECK ((type = 'REQUEST' AND suggested_by IS NULL) OR (type = 'SUGGESTION' AND suggested_by IS NOT NULL)),
  CONSTRAINT chk_join_requests_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'EXPIRED')),
  CONSTRAINT chk_join_requests_score  CHECK (match_score IS NULL OR match_score BETWEEN 0 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE favorite_trips (
  id         BIGINT   NOT NULL AUTO_INCREMENT,
  user_id    BIGINT   NOT NULL,
  trip_id    BIGINT   NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_favorite_trips_user_trip (user_id, trip_id),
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
  content    TEXT        NOT NULL,
  status     VARCHAR(20) NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin (UC52)',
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
  trip_id     BIGINT       NOT NULL COMMENT 'Every photo belongs to the group album of its trip (UC37)',
  uploaded_by BIGINT       NOT NULL,
  post_id     BIGINT       NULL COMMENT 'Set when the photo was attached to a post',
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
  content    VARCHAR(1000) NOT NULL,
  status     VARCHAR(20)   NOT NULL DEFAULT 'VISIBLE',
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
  content     VARCHAR(1000) NULL COMMENT 'At most 1,000 characters (GBR-08)',
  image_paths VARCHAR(1500) NULL COMMENT 'JSON array, at most 5 images of 5 MB (GBR-08)',
  status      VARCHAR(20)   NOT NULL DEFAULT 'VISIBLE',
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
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id       BIGINT       NOT NULL,
  suggested_by  BIGINT       NOT NULL,
  place_id      VARCHAR(255) NULL,
  activity_name VARCHAR(200) NOT NULL,
  description   VARCHAR(500) NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  responded_at  DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_activity_suggestions_trip_status (trip_id, status),
  CONSTRAINT fk_activity_suggestions_trips FOREIGN KEY (trip_id)      REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_activity_suggestions_users FOREIGN KEY (suggested_by) REFERENCES users (id),
  CONSTRAINT chk_activity_suggestions_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE polls (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  creator_id BIGINT       NOT NULL,
  question   VARCHAR(300) NOT NULL,
  status     VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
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
  poll_id       BIGINT       NOT NULL,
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
  user_id        BIGINT   NOT NULL,
  created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_poll_votes_poll_user (poll_id, user_id) COMMENT 'One vote per member per poll',
  KEY idx_poll_votes_option (poll_option_id),
  CONSTRAINT fk_poll_votes_polls        FOREIGN KEY (poll_id)        REFERENCES polls (id) ON DELETE CASCADE,
  CONSTRAINT fk_poll_votes_poll_options FOREIGN KEY (poll_option_id) REFERENCES poll_options (id) ON DELETE CASCADE,
  CONSTRAINT fk_poll_votes_users        FOREIGN KEY (user_id)        REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE checklist_items (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT       NOT NULL,
  created_by   BIGINT       NOT NULL,
  assigned_to  BIGINT       NULL,
  item_name    VARCHAR(200) NOT NULL,
  is_completed BOOLEAN      NOT NULL DEFAULT FALSE,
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
  title      VARCHAR(150) NOT NULL,
  content    TEXT         NOT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_group_notes_trip (trip_id),
  CONSTRAINT fk_group_notes_trips FOREIGN KEY (trip_id)    REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_group_notes_users FOREIGN KEY (created_by) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE place – owner: Tỉnh
-- ---------------------------------------------------------------------

CREATE TABLE location_shares (
  id         BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT        NOT NULL,
  user_id    BIGINT        NOT NULL,
  latitude   DECIMAL(10,7) NOT NULL,
  longitude  DECIMAL(10,7) NOT NULL,
  is_active  BOOLEAN       NOT NULL DEFAULT TRUE COMMENT 'Only the latest position is kept (GBR-12)',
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
  payer_id     BIGINT        NOT NULL,
  description  VARCHAR(255)  NOT NULL,
  amount       DECIMAL(12,0) NOT NULL,
  category     VARCHAR(20)   NOT NULL DEFAULT 'OTHER' COMMENT 'Same categories as budget_items, for planned vs actual (UC39)',
  split_type   VARCHAR(20)   NOT NULL DEFAULT 'EQUAL',
  expense_date DATE          NOT NULL,
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_expenses_trip_date (trip_id, expense_date),
  CONSTRAINT fk_expenses_trips FOREIGN KEY (trip_id)  REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_expenses_users FOREIGN KEY (payer_id) REFERENCES users (id),
  CONSTRAINT chk_expenses_amount CHECK (amount > 0),
  CONSTRAINT chk_expenses_split  CHECK (split_type IN ('EQUAL', 'CUSTOM')),
  CONSTRAINT chk_expenses_category CHECK (category IN ('FOOD', 'TRANSPORT', 'ACCOMMODATION', 'TICKET', 'OTHER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE expense_shares (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  expense_id        BIGINT        NOT NULL,
  user_id           BIGINT        NOT NULL,
  share_amount      DECIMAL(12,0) NOT NULL,
  created_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_expense_shares_expense_user (expense_id, user_id),
  KEY idx_expense_shares_user (user_id),
  CONSTRAINT fk_expense_shares_expenses FOREIGN KEY (expense_id) REFERENCES expenses (id) ON DELETE CASCADE,
  CONSTRAINT fk_expense_shares_users    FOREIGN KEY (user_id)    REFERENCES users (id),
  CONSTRAINT chk_expense_shares_amount CHECK (share_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE settlement_payments (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT        NOT NULL,
  payer_id     BIGINT        NOT NULL COMMENT 'Member who owes money (negative balance)',
  payee_id     BIGINT        NOT NULL COMMENT 'Member who receives it and confirms (UC40)',
  amount       DECIMAL(12,0) NOT NULL,
  status       VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING = payer says it is paid; CONFIRMED by the payee (GBR-23)',
  confirmed_at DATETIME      NULL,
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_settlement_payments_trip_status (trip_id, status),
  KEY idx_settlement_payments_payee (payee_id, status),
  CONSTRAINT fk_settlement_payments_trips FOREIGN KEY (trip_id)  REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_settlement_payments_payer FOREIGN KEY (payer_id) REFERENCES users (id),
  CONSTRAINT fk_settlement_payments_payee FOREIGN KEY (payee_id) REFERENCES users (id),
  CONSTRAINT chk_settlement_payments_amount CHECK (amount > 0),
  CONSTRAINT chk_settlement_payments_people CHECK (payer_id <> payee_id),
  CONSTRAINT chk_settlement_payments_status CHECK (status IN ('PENDING', 'CONFIRMED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE history – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE companion_reviews (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id        BIGINT       NOT NULL,
  reviewer_id    BIGINT       NOT NULL,
  reviewee_id    BIGINT       NOT NULL,
  rating         TINYINT      NOT NULL,
  criteria_score TINYINT      NULL COMMENT 'Only when the reviewee is the Trip Owner',
  comment        VARCHAR(1000) NULL,
  created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_companion_reviews_pair (trip_id, reviewer_id, reviewee_id),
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
  trip_id     BIGINT       NOT NULL,
  shared_by   BIGINT       NOT NULL,
  title       VARCHAR(150) NOT NULL,
  summary     TEXT         NULL,
  status      VARCHAR(20)  NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin when a report is handled (UC52)',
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
-- MODULE notification – owner: Long
-- ---------------------------------------------------------------------

CREATE TABLE notifications (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  type       VARCHAR(30)  NOT NULL COMMENT 'e.g. TRIP, INVITATION, MESSAGE, EXPENSE, SYSTEM',
  title      VARCHAR(150) NULL,
  content    VARCHAR(500) NOT NULL,
  link       VARCHAR(255) NULL,
  is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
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
  status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'A used category is set INACTIVE, never deleted (UC53)',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_categories_name (name),
  CONSTRAINT chk_report_categories_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE violation_reports (
  id                 BIGINT       NOT NULL AUTO_INCREMENT,
  reporter_id        BIGINT       NOT NULL,
  report_category_id BIGINT       NOT NULL,
  target_type        VARCHAR(20)  NOT NULL,
  target_id          BIGINT       NOT NULL COMMENT 'id in the table named by target_type',
  description        VARCHAR(1000) NULL,
  status             VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  handled_by         BIGINT       NULL,
  action             VARCHAR(20)  NULL,
  handled_at         DATETIME     NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_violation_reports_status (status, created_at),
  KEY idx_violation_reports_target (target_type, target_id),
  CONSTRAINT fk_violation_reports_reporter          FOREIGN KEY (reporter_id)        REFERENCES users (id),
  CONSTRAINT fk_violation_reports_report_categories FOREIGN KEY (report_category_id) REFERENCES report_categories (id),
  CONSTRAINT fk_violation_reports_handler           FOREIGN KEY (handled_by)         REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT chk_violation_reports_target CHECK (target_type IN ('TRIP', 'PROFILE', 'POST', 'COMMENT', 'MESSAGE', 'RECOMMENDED_TRIP')),
  CONSTRAINT chk_violation_reports_status CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
  CONSTRAINT chk_violation_reports_action CHECK (action IS NULL OR action IN ('HIDE_CONTENT', 'UNPUBLISH_TRIP', 'LOCK_ACCOUNT', 'NONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =====================================================================
-- Rules enforced in the Spring Boot services (not by the database)
-- 1. Creating a trip also creates its ACTIVE OWNER row in trip_members (one transaction);
--    trips.owner_id always equals the user of that OWNER row.
-- 2. Every trip action checks the actor's ACTIVE trip_members row (TripPermissionService):
--    only OWNER edits the itinerary, trip details, transports and expenses (GBR-02); posts,
--    comments, photos, polls, checklist items and group notes are edited by their creator or OWNER.
-- 3. Only users with is_verified = TRUE can publish an itinerary (GBR-17).
-- 4. A trips row is an itinerary while status = DRAFT; publishing it or accepting the first
--    other member sets status = UPCOMING (it is now a trip).
-- 5. At most one PENDING account_verifications row and one PENDING join_requests row per user
--    and trip; at most one PENDING owner_transfers row per trip.
-- 6. Join requests expire 72 hours after created_at (GBR-03, JOB-02); invitations 7 days (GBR-13).
-- 7. Owner vote: 48 hours, one vote per ACTIVE member; tie -> former owner picks within 24 hours,
--    otherwise the earliest-joined member; nobody voted -> earliest-joined member (GBR-11, JOB-07).
-- 8. Ratings only after the trip is COMPLETED (GBR-14); only COMPLETED trips can become
--    recommended trips (GBR-15).
-- 9. Live location is kept only while the trip is ONGOING and sharing is on (GBR-12).
-- 10. ID card and portrait photos are deleted after the Admin decision; set both paths to NULL.
-- 11. Poll voters, expense payers / shares, suggestion authors, review voters, settlement
--     payers / payees and vote candidates must belong to the same trip – foreign keys alone
--     cannot check this.
-- 12. Group review (GBR-22): at most one OPEN itinerary_reviews row per trip; only an itinerary
--     without Error-level issues can be submitted. CONFIRMED when more than half of the ACTIVE
--     members other than the owner approve, or when deadline_at passes without a change request;
--     CHANGES_REQUESTED when the deadline passes with a change request. Any edit by the owner
--     while OPEN sets the row to SUPERSEDED; editing a CONFIRMED itinerary needs a new review.
-- 13. Settlement (GBR-23): balance = paid expenses - shares - confirmed payments sent
--     + confirmed payments received; the suggested transfers are computed, not stored. Only the
--     payee confirms a payment. Expenses recorded before a CONFIRMED payment cannot be edited
--     or deleted.
-- 14. Match score (GBR-21) is computed from travel_profiles and trip_criteria when a trip is
--     viewed; join_requests.match_score keeps the value at the moment the request was sent.
-- 15. The phone number and date of birth are shown on a profile only as allowed by
--     user_settings.profile_visibility (UC08); date_of_birth must not be in the future.
-- 16. Accounts are never deleted (UC05). DEACTIVATED: the profile is hidden, the user cannot be
--     invited or found, and signing in again offers to reactivate (status back to ACTIVE).
--     The owner of a trip that is not COMPLETED must hand it over first (GBR-11). A LOCKED
--     account can only be unlocked by the Admin (GBR-06).
-- 17. When a trip has budget_items, trips.budget is their total; the expense page shows planned
--     vs actual per category (sum of expenses.amount with the same category).
-- =====================================================================

-- ---------------------------------------------------------------------
-- Reference data
-- ---------------------------------------------------------------------

-- Violation categories shown in the report form (UC11, UC53)
INSERT INTO report_categories (name, description) VALUES
  ('Spam',                  'Repeated or unwanted advertising content'),
  ('Scam',                  'Attempts to cheat other users out of money or personal data'),
  ('Harassment',            'Insults, threats or abusive behaviour towards other users'),
  ('Inappropriate content', 'Offensive, violent or sexual content'),
  ('Fake information',      'False or misleading trip or profile information'),
  ('Other',                 'Any other violation, described by the reporter');
