-- Turf Club ERP / MySQL 8.0.34+ / membership
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `membership` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `membership`.`membership_plan` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(40) NOT NULL,
  `name` VARCHAR(120) NOT NULL,
  `annual_fee` DECIMAL(18,2) NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `max_guests` SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  KEY `idx_membership_plan_entity_id` (`entity_id`),
  CONSTRAINT `fk_membership_plan_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_membership_plan_1` (`entity_id`,`code`),
  CONSTRAINT `chk_membership_plan_1` CHECK (`annual_fee` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `membership`.`club_member` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED NOT NULL,
  `plan_id` BIGINT UNSIGNED NOT NULL,
  `member_number` VARCHAR(50) NOT NULL,
  `joined_on` DATE NOT NULL,
  `expires_on` DATE,
  `status` ENUM('APPLIED','ACTIVE','SUSPENDED','EXPIRED','CANCELLED') NOT NULL DEFAULT 'APPLIED',
  KEY `idx_club_member_party_id` (`party_id`),
  CONSTRAINT `fk_club_member_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_club_member_plan_id` (`plan_id`),
  CONSTRAINT `fk_club_member_plan_id` FOREIGN KEY (`plan_id`) REFERENCES `membership`.`membership_plan` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_club_member_1` (`member_number`),
  UNIQUE KEY `uq_club_member_2` (`party_id`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `membership`.`member_dependent` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `member_id` BIGINT UNSIGNED NOT NULL,
  `dependent_party_id` BIGINT UNSIGNED NOT NULL,
  `relationship` VARCHAR(40) NOT NULL,
  `access_until` DATE,
  KEY `idx_member_dependent_member_id` (`member_id`),
  CONSTRAINT `fk_member_dependent_member_id` FOREIGN KEY (`member_id`) REFERENCES `membership`.`club_member` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_member_dependent_dependent_party_id` (`dependent_party_id`),
  CONSTRAINT `fk_member_dependent_dependent_party_id` FOREIGN KEY (`dependent_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_member_dependent_1` (`member_id`,`dependent_party_id`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `membership`.`membership_renewal` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `member_id` BIGINT UNSIGNED NOT NULL,
  `period_start` DATE NOT NULL,
  `period_end` DATE NOT NULL,
  `fee_amount` DECIMAL(18,2) NOT NULL,
  `status` ENUM('DUE','INVOICED','PAID','WAIVED') NOT NULL DEFAULT 'DUE',
  KEY `idx_membership_renewal_member_id` (`member_id`),
  CONSTRAINT `fk_membership_renewal_member_id` FOREIGN KEY (`member_id`) REFERENCES `membership`.`club_member` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_membership_renewal_1` (`member_id`,`period_start`),
  CONSTRAINT `chk_membership_renewal_1` CHECK (`period_end` >= `period_start`),
  CONSTRAINT `chk_membership_renewal_2` CHECK (`fee_amount` >= 0)
) ENGINE=InnoDB;
