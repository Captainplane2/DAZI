CREATE DATABASE IF NOT EXISTS dageban DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE dageban;

CREATE TABLE IF NOT EXISTS `user` (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, email VARCHAR(100) NOT NULL, password_hash VARCHAR(64) NOT NULL, nickname VARCHAR(30) NOT NULL, avatar VARCHAR(255) NULL,
 role TINYINT NOT NULL DEFAULT 0, school_code VARCHAR(16) NOT NULL, verify_level TINYINT NOT NULL DEFAULT 1, gender TINYINT NOT NULL DEFAULT 0, credit_score INT NOT NULL DEFAULT 80,
 preset_tags_json JSON NULL, custom_tags_json JSON NULL, freeze_count INT NOT NULL DEFAULT 0,
 frozen_until DATETIME NULL, status TINYINT NOT NULL DEFAULT 1, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_email (email), KEY idx_role (role), KEY idx_school (school_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS student_verify (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, user_id BIGINT UNSIGNED NOT NULL, code_hash CHAR(64) NOT NULL, code_cipher VARCHAR(256) NULL,
 school_code VARCHAR(16) NULL, gender TINYINT NULL, valid_until DATE NULL, status TINYINT NOT NULL DEFAULT 0, fail_reason VARCHAR(120) NULL,
 reject_reason VARCHAR(200) NULL, admin_id BIGINT UNSIGNED NULL, reviewed_at DATETIME NULL, updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_user_id (user_id), UNIQUE KEY uk_code_hash (code_hash), KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS gathering (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, initiator_id BIGINT UNSIGNED NOT NULL, initiator_school VARCHAR(16) NOT NULL, category VARCHAR(20) NOT NULL, title VARCHAR(30) NOT NULL,
 preset_tags_json JSON NULL, custom_tags_json JSON NULL,
 description VARCHAR(200) NULL, start_time DATETIME NOT NULL, end_time DATETIME NOT NULL, free_cancel_minutes INT NOT NULL DEFAULT 120, attendance_window_minutes INT NOT NULL DEFAULT 30,
 min_people INT NOT NULL DEFAULT 2, max_people INT NOT NULL DEFAULT 4, current_people INT NOT NULL DEFAULT 1, gender_limit TINYINT NOT NULL DEFAULT 0, school_scope TINYINT NOT NULL DEFAULT 2,
 cost_type TINYINT NOT NULL DEFAULT 1, budget_per_person DECIMAL(8,2) NULL, poi_id VARCHAR(64) NULL, location_name VARCHAR(100) NOT NULL, address VARCHAR(200) NULL,
 lat DECIMAL(10,6) NOT NULL, lng DECIMAL(10,6) NOT NULL, status TINYINT NOT NULL DEFAULT 1, credit_settled TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_initiator (initiator_id), KEY idx_filter (status,school_scope,initiator_school,category), KEY idx_status_start (status,start_time), KEY idx_status_end (status,end_time), KEY idx_settle (status,credit_settled,end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS gathering_member (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, gathering_id BIGINT UNSIGNED NOT NULL, user_id BIGINT UNSIGNED NOT NULL, role TINYINT NOT NULL DEFAULT 2, status TINYINT NOT NULL DEFAULT 1,
 attendance_status TINYINT NOT NULL DEFAULT 0, no_show_penalized TINYINT NOT NULL DEFAULT 0, joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, canceled_at DATETIME NULL, attendance_at DATETIME NULL,
 PRIMARY KEY (id), UNIQUE KEY uk_gath_user (gathering_id,user_id), KEY idx_gath_status (gathering_id,status), KEY idx_user_status (user_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS chat_room (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, gathering_id BIGINT UNSIGNED NOT NULL, status TINYINT NOT NULL DEFAULT 1, readonly_at DATETIME NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_gathering_id (gathering_id), KEY idx_status_readonly (status,readonly_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS chat_message (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, room_id BIGINT UNSIGNED NOT NULL, sender_id BIGINT UNSIGNED NOT NULL, role_tag TINYINT NOT NULL, msg_type TINYINT NOT NULL DEFAULT 1,
 is_recalled TINYINT NOT NULL DEFAULT 0, recalled_by BIGINT NULL, recalled_at DATETIME NULL,
 content VARCHAR(1000) NOT NULL, extra_json JSON NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_room_id_time (room_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS review (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, gathering_id BIGINT UNSIGNED NOT NULL, from_user_id BIGINT UNSIGNED NOT NULL, to_user_id BIGINT UNSIGNED NOT NULL, rating TINYINT NOT NULL COMMENT '成员互评 1 至 5 星',
 is_absent TINYINT NOT NULL DEFAULT 0,
 tags_json JSON NULL, comment VARCHAR(200) NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_gath_from_to (gathering_id,from_user_id,to_user_id), KEY idx_to_user (to_user_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS credit_log (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, user_id BIGINT UNSIGNED NOT NULL, change_val INT NOT NULL, balance_after INT NOT NULL, reason_type VARCHAR(30) NOT NULL,
 ref_gathering_id BIGINT UNSIGNED NULL, remark VARCHAR(120) NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_user_time (user_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS friendship (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, user_id BIGINT UNSIGNED NOT NULL, friend_id BIGINT UNSIGNED NOT NULL, source_gathering_id BIGINT UNSIGNED NOT NULL,
 status TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_user_friend (user_id,friend_id), KEY idx_friend_status (friend_id,status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS post (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, author_id BIGINT UNSIGNED NOT NULL, gathering_id BIGINT UNSIGNED NULL, content VARCHAR(500) NOT NULL,
 images_json JSON NULL, status TINYINT NOT NULL DEFAULT 1, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_status_time (status,created_at), KEY idx_author (author_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS report (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, reporter_id BIGINT UNSIGNED NOT NULL, target_type TINYINT NOT NULL, target_id BIGINT UNSIGNED NOT NULL,
 gathering_id BIGINT UNSIGNED NULL, reason VARCHAR(300) NOT NULL, evidence_imgs JSON NULL, status TINYINT NOT NULL DEFAULT 0, admin_id BIGINT UNSIGNED NULL,
 admin_remark VARCHAR(200) NULL, handled_at DATETIME NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_status_time (status,created_at), KEY idx_gathering (gathering_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS notification (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, user_id BIGINT UNSIGNED NOT NULL, type VARCHAR(30) NOT NULL, title VARCHAR(60) NOT NULL, content VARCHAR(240) NOT NULL,
 ref_id BIGINT UNSIGNED NULL, is_read TINYINT NOT NULL DEFAULT 0, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), KEY idx_user_read_time (user_id,is_read,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS sensitive_word (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, word VARCHAR(50) NOT NULL, level TINYINT NOT NULL DEFAULT 1, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_word (word)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS gathering_feedback (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, gathering_id BIGINT UNSIGNED NOT NULL, user_id BIGINT UNSIGNED NOT NULL,
 overall_score TINYINT NOT NULL, tags_json JSON NULL, tag_match TINYINT NULL, want_again TINYINT NULL,
 comment VARCHAR(200) NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_gath_user (gathering_id,user_id), KEY idx_user_time (user_id,created_at), KEY idx_gath (gathering_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS gathering_block (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT, gathering_id BIGINT UNSIGNED NOT NULL, user_id BIGINT UNSIGNED NOT NULL,
 created_by BIGINT UNSIGNED NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (id), UNIQUE KEY uk_gath_block_user (gathering_id,user_id), KEY idx_block_gath (gathering_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
