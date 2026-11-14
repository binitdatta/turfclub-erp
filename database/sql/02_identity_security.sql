-- Turf Club ERP / MySQL 8.0.34+ / identity_security
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `identity_security` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `identity_security`.`app_user` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED,
  `username` VARCHAR(120) NOT NULL,
  `external_subject` VARCHAR(255),
  `identity_provider` VARCHAR(100),
  `enabled` BOOLEAN NOT NULL DEFAULT TRUE,
  `last_login_at` DATETIME(6),
  KEY `idx_app_user_party_id` (`party_id`),
  CONSTRAINT `fk_app_user_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_app_user_1` (`username`),
  UNIQUE KEY `uq_app_user_2` (`identity_provider`,`external_subject`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `identity_security`.`app_role` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `code` VARCHAR(60) NOT NULL,
  `description` VARCHAR(250),
  UNIQUE KEY `uq_app_role_1` (`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `identity_security`.`permission` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `code` VARCHAR(90) NOT NULL,
  `description` VARCHAR(250),
  UNIQUE KEY `uq_permission_1` (`code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `identity_security`.`role_permission` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `role_id` BIGINT UNSIGNED NOT NULL,
  `permission_id` BIGINT UNSIGNED NOT NULL,
  KEY `idx_role_permission_role_id` (`role_id`),
  CONSTRAINT `fk_role_permission_role_id` FOREIGN KEY (`role_id`) REFERENCES `identity_security`.`app_role` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_role_permission_permission_id` (`permission_id`),
  CONSTRAINT `fk_role_permission_permission_id` FOREIGN KEY (`permission_id`) REFERENCES `identity_security`.`permission` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_role_permission_1` (`role_id`,`permission_id`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `identity_security`.`user_role` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `user_id` BIGINT UNSIGNED NOT NULL,
  `role_id` BIGINT UNSIGNED NOT NULL,
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `valid_from` DATETIME(6) NOT NULL,
  `valid_to` DATETIME(6),
  KEY `idx_user_role_user_id` (`user_id`),
  CONSTRAINT `fk_user_role_user_id` FOREIGN KEY (`user_id`) REFERENCES `identity_security`.`app_user` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_user_role_role_id` (`role_id`),
  CONSTRAINT `fk_user_role_role_id` FOREIGN KEY (`role_id`) REFERENCES `identity_security`.`app_role` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_user_role_entity_id` (`entity_id`),
  CONSTRAINT `fk_user_role_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_user_role_1` CHECK (`valid_to` IS NULL OR `valid_to` > `valid_from`)
) ENGINE=InnoDB;
