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
DROP TABLE IF EXISTS reminders;
DROP TABLE IF EXISTS trip_members;
DROP TABLE IF EXISTS invitations;
DROP TABLE IF EXISTS invite_suggestions;
DROP TABLE IF EXISTS owner_transfers;
DROP TABLE IF EXISTS owner_transfer_votes;
DROP TABLE IF EXISTS trip_criteria;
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
  password_hash      VARCHAR(60)  NOT NULL COMMENT 'BCrypt hash',
  avatar_url         VARCHAR(255) NULL,
  role               VARCHAR(20)  NOT NULL DEFAULT 'TRAVELER',
  status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'LOCKED by the Admin (UC78, GBR-06)',
  email_verified     BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'TRUE after UC02',
  is_verified        BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'Account verified by the Admin (UC84); needed to publish a trip (GBR-17)',
  failed_login_count INT          NOT NULL DEFAULT 0,
  lock_until         DATETIME     NULL COMMENT 'Sign-in blocked until this time after 5 failed attempts',
  last_login_at      DATETIME     NULL,
  created_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_email (email),
  UNIQUE KEY uk_users_username (username),
  CONSTRAINT chk_users_role   CHECK (role IN ('TRAVELER', 'ADMIN')),
  CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'LOCKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE travel_profiles (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  user_id      BIGINT       NOT NULL,
  age          TINYINT      NULL,
  gender       VARCHAR(20)  NULL,
  interests    VARCHAR(500) NULL COMMENT 'Comma-separated interest codes',
  budget_level VARCHAR(20)  NULL,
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
  invite_permission  VARCHAR(20) NOT NULL DEFAULT 'EVERYONE' COMMENT 'Who may send friend requests and trip invitations (UC09)',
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
  CONSTRAINT chk_user_settings_visibility CHECK (profile_visibility IN ('PUBLIC', 'FRIENDS', 'PRIVATE')),
  CONSTRAINT chk_user_settings_invite     CHECK (invite_permission IN ('EVERYONE', 'FRIENDS', 'NOBODY'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE friendships (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  requester_id BIGINT      NOT NULL,
  addressee_id BIGINT      NOT NULL,
  status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  responded_at DATETIME    NULL,
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_friendships_pair (requester_id, addressee_id),
  KEY idx_friendships_addressee_status (addressee_id, status),
  CONSTRAINT fk_friendships_requester FOREIGN KEY (requester_id) REFERENCES users (id),
  CONSTRAINT fk_friendships_addressee FOREIGN KEY (addressee_id) REFERENCES users (id),
  CONSTRAINT chk_friendships_status CHECK (status IN ('PENDING', 'ACCEPTED', 'BLOCKED')),
  CONSTRAINT chk_friendships_self   CHECK (requester_id <> addressee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE account_verifications (
  id                  BIGINT       NOT NULL AUTO_INCREMENT,
  user_id             BIGINT       NOT NULL,
  id_card_image_path  VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
  portrait_image_path VARCHAR(255) NULL COMMENT 'Private folder; set to NULL after the photo is deleted (GBR-17)',
  status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  reviewed_by         BIGINT       NULL COMMENT 'Admin who decided (UC84)',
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
  destination            VARCHAR(150) NOT NULL,
  start_date             DATE         NOT NULL,
  end_date               DATE         NOT NULL,
  budget                 DECIMAL(12,0) NULL,
  party_size             TINYINT      NOT NULL DEFAULT 1,
  interests              VARCHAR(500) NULL,
  travel_style           VARCHAR(20)  NULL,
  status                 VARCHAR(20)  NOT NULL DEFAULT 'UPCOMING' COMMENT 'UPCOMING -> ONGOING -> COMPLETED (JOB-01)',
  is_published           BOOLEAN      NOT NULL DEFAULT FALSE COMMENT 'UC39 / UC40; switched off by JOB-04',
  published_at           DATETIME     NULL,
  share_token_hash       CHAR(64)     NULL COMMENT 'View-only link (UC74), SHA-256',
  feasibility_checked_at DATETIME     NULL COMMENT 'Last AI feasibility check (UC24)',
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
  CONSTRAINT chk_trips_status     CHECK (status IN ('UPCOMING', 'ONGOING', 'COMPLETED'))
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
  sequence       SMALLINT      NOT NULL COMMENT 'Order in the day; not unique so that reordering (UC26) can swap rows',
  activity_type  VARCHAR(20)   NOT NULL DEFAULT 'PLACE' COMMENT 'PLACE (Google), CUSTOM (UC30), TRANSIT (UC31)',
  place_id       VARCHAR(255)  NULL COMMENT 'Google Places ID; NULL for custom places',
  place_name     VARCHAR(200)  NOT NULL,
  address        VARCHAR(300)  NULL,
  latitude       DECIMAL(10,7) NULL,
  longitude      DECIMAL(10,7) NULL,
  start_time     TIME          NULL,
  end_time       TIME          NULL,
  estimated_cost DECIMAL(12,0) NOT NULL DEFAULT 0,
  details        VARCHAR(500)  NULL COMMENT 'Flight / train number or custom address',
  reason         VARCHAR(500)  NULL COMMENT 'Why the AI chose this place (UC15)',
  locked         BOOLEAN       NOT NULL DEFAULT FALSE COMMENT 'Kept when its section is regenerated (UC32)',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_activities_day_seq (day_id, sequence),
  KEY idx_activities_place (place_id),
  CONSTRAINT fk_activities_itinerary_days FOREIGN KEY (day_id) REFERENCES itinerary_days (id) ON DELETE CASCADE,
  CONSTRAINT chk_activities_type  CHECK (activity_type IN ('PLACE', 'CUSTOM', 'TRANSIT')),
  CONSTRAINT chk_activities_cost  CHECK (estimated_cost >= 0),
  CONSTRAINT chk_activities_time  CHECK (start_time IS NULL OR end_time IS NULL OR end_time >= start_time),
  CONSTRAINT chk_activities_lat   CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
  CONSTRAINT chk_activities_lng   CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE budget_items (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  trip_id        BIGINT        NOT NULL,
  category       VARCHAR(20)   NOT NULL,
  planned_amount DECIMAL(12,0) NOT NULL DEFAULT 0,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_budget_items_trip_category (trip_id, category),
  CONSTRAINT fk_budget_items_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT chk_budget_items_category CHECK (category IN ('FOOD', 'TRANSPORT', 'ACCOMMODATION', 'TICKET')),
  CONSTRAINT chk_budget_items_amount   CHECK (planned_amount >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE booking_files (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT       NOT NULL,
  uploaded_by  BIGINT       NOT NULL,
  file_name    VARCHAR(255) NOT NULL COMMENT 'Original file name shown to users',
  file_path    VARCHAR(255) NOT NULL COMMENT 'Relative path in file storage',
  content_type VARCHAR(100) NOT NULL,
  file_size    INT          NOT NULL COMMENT 'Bytes, at most 5 MB',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_booking_files_trip (trip_id),
  CONSTRAINT fk_booking_files_trips FOREIGN KEY (trip_id)     REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_booking_files_users FOREIGN KEY (uploaded_by) REFERENCES users (id),
  CONSTRAINT chk_booking_files_size CHECK (file_size BETWEEN 1 AND 5242880)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE reminders (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT       NOT NULL,
  user_id    BIGINT       NOT NULL,
  content    VARCHAR(500) NOT NULL,
  remind_at  DATETIME     NOT NULL,
  channel    VARCHAR(20)  NOT NULL DEFAULT 'IN_APP',
  sent_at    DATETIME     NULL COMMENT 'Set by JOB-06',
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_reminders_due (sent_at, remind_at),
  KEY idx_reminders_trip_user (trip_id, user_id),
  CONSTRAINT fk_reminders_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_reminders_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT chk_reminders_channel CHECK (channel IN ('IN_APP', 'EMAIL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE member – owner: Bắc
-- ---------------------------------------------------------------------

CREATE TABLE trip_members (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id    BIGINT      NOT NULL,
  user_id    BIGINT      NOT NULL,
  role       VARCHAR(20) NOT NULL DEFAULT 'MEMBER' COMMENT 'OWNER, MEMBER, CO_PLANNER, TREASURER (UC36, GBR-02)',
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
  CONSTRAINT chk_trip_members_role   CHECK (role IN ('OWNER', 'MEMBER', 'CO_PLANNER', 'TREASURER')),
  CONSTRAINT chk_trip_members_status CHECK (status IN ('ACTIVE', 'LEFT', 'REMOVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE invitations (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id       BIGINT       NOT NULL,
  inviter_id    BIGINT       NOT NULL,
  type          VARCHAR(20)  NOT NULL COMMENT 'FRIEND, EMAIL or LINK (UC33, UC41)',
  invitee_id    BIGINT       NULL COMMENT 'NULL for join links and not-yet-registered emails',
  invitee_email VARCHAR(100) NULL,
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
  CONSTRAINT chk_invitations_type   CHECK (type IN ('FRIEND', 'EMAIL', 'LINK')),
  CONSTRAINT chk_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'REVOKED', 'EXPIRED')),
  CONSTRAINT chk_invitations_target CHECK (
    (type = 'FRIEND' AND invitee_id IS NOT NULL) OR
    (type = 'EMAIL'  AND invitee_email IS NOT NULL AND token_hash IS NOT NULL) OR
    (type = 'LINK'   AND token_hash IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE invite_suggestions (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id       BIGINT       NOT NULL,
  suggested_by  BIGINT       NOT NULL COMMENT 'Trip Member who suggests (UC82)',
  invitee_id    BIGINT       NULL COMMENT 'Friend of the member',
  invitee_email VARCHAR(100) NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'Owner decides in UC35 (GBR-18)',
  invitation_id BIGINT       NULL COMMENT 'Invitation created after approval',
  reviewed_at   DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_invite_suggestions_trip_status (trip_id, status),
  CONSTRAINT fk_invite_suggestions_trips       FOREIGN KEY (trip_id)       REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_invite_suggestions_suggester   FOREIGN KEY (suggested_by)  REFERENCES users (id) ON DELETE CASCADE,
  CONSTRAINT fk_invite_suggestions_invitee     FOREIGN KEY (invitee_id)    REFERENCES users (id),
  CONSTRAINT fk_invite_suggestions_invitations FOREIGN KEY (invitation_id) REFERENCES invitations (id) ON DELETE SET NULL,
  CONSTRAINT chk_invite_suggestions_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT chk_invite_suggestions_target CHECK (invitee_id IS NOT NULL OR invitee_email IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE owner_transfers (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  trip_id         BIGINT      NOT NULL,
  old_owner_id    BIGINT      NOT NULL,
  new_owner_id    BIGINT      NULL,
  status          VARCHAR(20) NOT NULL DEFAULT 'PENDING',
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
  CONSTRAINT chk_owner_transfers_status CHECK (status IN ('PENDING', 'COMPLETED', 'CANCELLED'))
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
  budget_level VARCHAR(20)  NULL,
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
  CONSTRAINT chk_trip_criteria_budget CHECK (budget_level IS NULL OR budget_level IN ('LOW', 'MEDIUM', 'HIGH')),
  CONSTRAINT chk_trip_criteria_style  CHECK (travel_style IS NULL OR travel_style IN ('RELAXED', 'BALANCED', 'ADVENTUROUS')),
  CONSTRAINT chk_trip_criteria_slots  CHECK (open_slots >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE discovery – owner: Tùng
-- ---------------------------------------------------------------------

CREATE TABLE join_requests (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  trip_id      BIGINT       NOT NULL,
  user_id      BIGINT       NOT NULL,
  message      VARCHAR(500) NULL,
  match_score  DECIMAL(5,2) NULL COMMENT 'Match % when the request was sent (UC45)',
  status       VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
  responded_at DATETIME     NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Expires 72 hours later (GBR-03, JOB-02)',
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_join_requests_trip_status (trip_id, status),
  KEY idx_join_requests_user_status (user_id, status),
  KEY idx_join_requests_pending (status, created_at),
  CONSTRAINT fk_join_requests_trips FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_join_requests_users FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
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
  status     VARCHAR(20) NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin (UC80)',
  created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_posts_trip_time (trip_id, created_at),
  CONSTRAINT fk_posts_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_posts_users FOREIGN KEY (author_id) REFERENCES users (id),
  CONSTRAINT chk_posts_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE photos (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  post_id    BIGINT       NOT NULL,
  file_path  VARCHAR(255) NOT NULL,
  created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_photos_post (post_id),
  CONSTRAINT fk_photos_posts FOREIGN KEY (post_id) REFERENCES posts (id) ON DELETE CASCADE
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
-- MODULE groupplan – owner: Tùng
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
  split_type   VARCHAR(20)   NOT NULL DEFAULT 'EQUAL',
  expense_date DATE          NOT NULL,
  created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_expenses_trip_date (trip_id, expense_date),
  CONSTRAINT fk_expenses_trips FOREIGN KEY (trip_id)  REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_expenses_users FOREIGN KEY (payer_id) REFERENCES users (id),
  CONSTRAINT chk_expenses_amount CHECK (amount > 0),
  CONSTRAINT chk_expenses_split  CHECK (split_type IN ('EQUAL', 'CUSTOM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE expense_shares (
  id                BIGINT        NOT NULL AUTO_INCREMENT,
  expense_id        BIGINT        NOT NULL,
  user_id           BIGINT        NOT NULL,
  share_amount      DECIMAL(12,0) NOT NULL,
  settlement_status VARCHAR(20)   NOT NULL DEFAULT 'UNPAID',
  settled_at        DATETIME      NULL,
  created_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_expense_shares_expense_user (expense_id, user_id),
  KEY idx_expense_shares_user (user_id, settlement_status),
  CONSTRAINT fk_expense_shares_expenses FOREIGN KEY (expense_id) REFERENCES expenses (id) ON DELETE CASCADE,
  CONSTRAINT fk_expense_shares_users    FOREIGN KEY (user_id)    REFERENCES users (id),
  CONSTRAINT chk_expense_shares_amount CHECK (share_amount >= 0),
  CONSTRAINT chk_expense_shares_status CHECK (settlement_status IN ('UNPAID', 'PAID'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE history – owner: Ánh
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
  status      VARCHAR(20)  NOT NULL DEFAULT 'VISIBLE' COMMENT 'HIDDEN by the Admin (UC79)',
  is_featured BOOLEAN      NOT NULL DEFAULT FALSE,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_recommended_trips_trip (trip_id),
  KEY idx_recommended_trips_status (status, is_featured),
  CONSTRAINT fk_recommended_trips_trips FOREIGN KEY (trip_id)   REFERENCES trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_recommended_trips_users FOREIGN KEY (shared_by) REFERENCES users (id),
  CONSTRAINT chk_recommended_trips_status CHECK (status IN ('VISIBLE', 'HIDDEN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE recommended_feedbacks (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  recommended_trip_id BIGINT        NOT NULL,
  user_id             BIGINT        NOT NULL,
  is_liked            BOOLEAN       NOT NULL DEFAULT FALSE,
  comment             VARCHAR(1000) NULL,
  created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_recommended_feedbacks_trip_user (recommended_trip_id, user_id),
  CONSTRAINT fk_recommended_feedbacks_recommended_trips FOREIGN KEY (recommended_trip_id) REFERENCES recommended_trips (id) ON DELETE CASCADE,
  CONSTRAINT fk_recommended_feedbacks_users             FOREIGN KEY (user_id)             REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------
-- MODULE notification – owner: Ánh
-- ---------------------------------------------------------------------

CREATE TABLE notifications (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  user_id    BIGINT       NOT NULL,
  type       VARCHAR(30)  NOT NULL COMMENT 'e.g. TRIP, INVITATION, MESSAGE, EXPENSE, SYSTEM',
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
  status      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'A used category is set INACTIVE, never deleted (UC81)',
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
  CONSTRAINT chk_violation_reports_target CHECK (target_type IN ('TRIP', 'PROFILE', 'POST', 'COMMENT', 'MESSAGE', 'RECOMMENDED_TRIP', 'FEEDBACK')),
  CONSTRAINT chk_violation_reports_status CHECK (status IN ('PENDING', 'RESOLVED', 'DISMISSED')),
  CONSTRAINT chk_violation_reports_action CHECK (action IS NULL OR action IN ('HIDE_CONTENT', 'UNPUBLISH_TRIP', 'LOCK_ACCOUNT', 'NONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =====================================================================
-- Rules enforced in the Spring Boot services (not by the database)
-- 1. Creating a trip also creates its ACTIVE OWNER row in trip_members (one transaction);
--    trips.owner_id always equals the user of that OWNER row.
-- 2. Every trip action checks the actor's ACTIVE trip_members row (TripPermissionService):
--    only OWNER edits the itinerary and trip details (GBR-02); OWNER or CO_PLANNER manage
--    polls, checklist, group notes and booking files; OWNER or TREASURER manage expenses.
-- 3. Only users with is_verified = TRUE can publish a trip (GBR-17).
-- 4. A friendship pair is stored once whatever the direction: check (A,B) and (B,A) before insert.
-- 5. At most one PENDING account_verifications row and one PENDING join_requests row per user
--    and trip; at most one PENDING owner_transfers row per trip.
-- 6. Join requests expire 72 hours after created_at (GBR-03, JOB-02); invitations 7 days (GBR-13).
-- 7. Owner vote: 48 hours, one vote per ACTIVE member; tie -> former owner picks within 24 hours,
--    otherwise the earliest-joined member; nobody voted -> earliest-joined member (GBR-11, JOB-07).
-- 8. Ratings only after the trip is COMPLETED (GBR-14); only COMPLETED trips can become
--    recommended trips (GBR-15).
-- 9. Live location is kept only while the trip is ONGOING and sharing is on (GBR-12).
-- 10. ID card and portrait photos are deleted after the Admin decision; set both paths to NULL.
-- 11. Poll voters, expense payers / shares, suggestion authors and vote candidates must belong
--     to the same trip – foreign keys alone cannot check this.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Reference data
-- ---------------------------------------------------------------------

-- Violation categories shown in the report form (UC75, UC81)
INSERT INTO report_categories (name, description) VALUES
  ('Spam',                  'Repeated or unwanted advertising content'),
  ('Scam',                  'Attempts to cheat other users out of money or personal data'),
  ('Harassment',            'Insults, threats or abusive behaviour towards other users'),
  ('Inappropriate content', 'Offensive, violent or sexual content'),
  ('Fake information',      'False or misleading trip or profile information'),
  ('Other',                 'Any other violation, described by the reporter');
