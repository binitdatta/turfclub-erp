-- Turf Club ERP / MySQL 8.0.34+ / racing_participants
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `racing_participants` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `racing_participants`.`participant_license` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `party_id` BIGINT UNSIGNED NOT NULL,
  `license_type` ENUM('JOCKEY','TRAINER','OWNER','OFFICIAL') NOT NULL,
  `license_no` VARCHAR(70) NOT NULL,
  `issuing_authority` VARCHAR(140) NOT NULL,
  `valid_from` DATE NOT NULL,
  `valid_to` DATE NOT NULL,
  `status` ENUM('ACTIVE','SUSPENDED','EXPIRED','REVOKED') NOT NULL DEFAULT 'ACTIVE',
  KEY `idx_participant_license_party_id` (`party_id`),
  CONSTRAINT `fk_participant_license_party_id` FOREIGN KEY (`party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_participant_license_1` (`issuing_authority`,`license_no`),
  CONSTRAINT `chk_participant_license_1` CHECK (`valid_to` >= `valid_from`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_participants`.`horse_trainer_assignment` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `horse_id` BIGINT UNSIGNED NOT NULL,
  `trainer_party_id` BIGINT UNSIGNED NOT NULL,
  `start_date` DATE NOT NULL,
  `end_date` DATE,
  KEY `idx_horse_trainer_assignment_horse_id` (`horse_id`),
  CONSTRAINT `fk_horse_trainer_assignment_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_horse_trainer_assignment_trainer_party_id` (`trainer_party_id`),
  CONSTRAINT `fk_horse_trainer_assignment_trainer_party_id` FOREIGN KEY (`trainer_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_horse_trainer_assignment_1` CHECK (`end_date` IS NULL OR `end_date` >= `start_date`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `racing_participants`.`jockey_contract` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `jockey_party_id` BIGINT UNSIGNED NOT NULL,
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `start_date` DATE NOT NULL,
  `end_date` DATE,
  `base_fee` DECIMAL(18,2) NOT NULL DEFAULT 0,
  `currency` CHAR(3) NOT NULL,
  KEY `idx_jockey_contract_jockey_party_id` (`jockey_party_id`),
  CONSTRAINT `fk_jockey_contract_jockey_party_id` FOREIGN KEY (`jockey_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_jockey_contract_entity_id` (`entity_id`),
  CONSTRAINT `fk_jockey_contract_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_jockey_contract_1` CHECK (`base_fee` >= 0)
) ENGINE=InnoDB;
