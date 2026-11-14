-- Turf Club ERP / MySQL 8.0.34+ / enterprise_core
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `enterprise_core` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`legal_entity` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `code` VARCHAR(24) NOT NULL,
  `name` VARCHAR(180) NOT NULL,
  `tax_identifier` VARCHAR(60),
  `base_currency` CHAR(3) NOT NULL,
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  UNIQUE KEY `uq_legal_entity_1` (`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`venue` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `code` VARCHAR(30) NOT NULL,
  `name` VARCHAR(180) NOT NULL,
  `timezone_name` VARCHAR(64) NOT NULL,
  `address` VARCHAR(400),
  KEY `idx_venue_entity_id` (`entity_id`),
  CONSTRAINT `fk_venue_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_venue_1` (`entity_id`,`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`party` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_type` ENUM('PERSON','ORGANIZATION') NOT NULL,
  `display_name` VARCHAR(200) NOT NULL,
  `external_ref` VARCHAR(80),
  `email` VARCHAR(254),
  `phone` VARCHAR(40),
  `status` ENUM('ACTIVE','INACTIVE','BLOCKED') NOT NULL DEFAULT 'ACTIVE',
  UNIQUE KEY `uq_party_1` (`external_ref`),
  KEY `idx_party_q1` (`display_name`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`party_address` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED NOT NULL,
  `address_type` VARCHAR(30) NOT NULL,
  `line1` VARCHAR(180) NOT NULL,
  `city` VARCHAR(100) NOT NULL,
  `region` VARCHAR(100),
  `postal_code` VARCHAR(24),
  `country_code` CHAR(2) NOT NULL,
  `is_primary` BOOLEAN NOT NULL DEFAULT FALSE,
  KEY `idx_party_address_party_id` (`party_id`),
  CONSTRAINT `fk_party_address_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`employee` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED NOT NULL,
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `employee_no` VARCHAR(32) NOT NULL,
  `start_date` DATE NOT NULL,
  `end_date` DATE,
  `status` VARCHAR(24) NOT NULL,
  KEY `idx_employee_party_id` (`party_id`),
  CONSTRAINT `fk_employee_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_employee_entity_id` (`entity_id`),
  CONSTRAINT `fk_employee_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_employee_1` (`entity_id`,`employee_no`),
  CONSTRAINT `chk_employee_1` CHECK (`end_date` IS NULL OR `end_date` >= `start_date`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `enterprise_core`.`business_calendar` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `venue_id` BIGINT UNSIGNED NOT NULL,
  `business_date` DATE NOT NULL,
  `is_open` BOOLEAN NOT NULL DEFAULT TRUE,
  `notes` VARCHAR(250),
  KEY `idx_business_calendar_venue_id` (`venue_id`),
  CONSTRAINT `fk_business_calendar_venue_id` FOREIGN KEY (`venue_id`) REFERENCES `enterprise_core`.`venue` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_business_calendar_1` (`venue_id`,`business_date`)
) ENGINE=InnoDB;
