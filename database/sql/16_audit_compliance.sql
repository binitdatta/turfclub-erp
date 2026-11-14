-- Turf Club ERP / MySQL 8.0.34+ / audit_compliance
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `audit_compliance` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `audit_compliance`.`audit_event` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `event_uuid` CHAR(36) NOT NULL,
  `event_time` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `schema_name` VARCHAR(64) NOT NULL,
  `table_name` VARCHAR(64) NOT NULL,
  `record_id` BIGINT UNSIGNED NOT NULL,
  `action` ENUM('INSERT','UPDATE','DELETE') NOT NULL,
  `actor` VARCHAR(128) NOT NULL,
  `request_id` VARCHAR(128),
  `before_json` JSON,
  `after_json` JSON,
  UNIQUE KEY `uq_audit_event_1` (`event_uuid`),
  KEY `idx_audit_event_q1` (`schema_name`,`table_name`,`record_id`,`event_time`),
  KEY `idx_audit_event_q2` (`actor`,`event_time`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `audit_compliance`.`security_event` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `event_time` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `actor` VARCHAR(128),
  `event_type` VARCHAR(70) NOT NULL,
  `resource` VARCHAR(200),
  `outcome` VARCHAR(30) NOT NULL,
  `client_ip` VARCHAR(45),
  `request_id` VARCHAR(128),
  `details` JSON,
  KEY `idx_security_event_q1` (`event_time`,`event_type`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `audit_compliance`.`business_exception` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `source_module` VARCHAR(50) NOT NULL,
  `entity_ref` VARCHAR(120) NOT NULL,
  `exception_code` VARCHAR(80) NOT NULL,
  `severity` ENUM('INFO','WARNING','ERROR','CRITICAL') NOT NULL,
  `details` JSON,
  `resolved_at` DATETIME(6),
  KEY `idx_business_exception_q1` (`source_module`,`exception_code`)
) ENGINE=InnoDB;
