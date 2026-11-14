-- Turf Club ERP / MySQL 8.0.34+ / horse_registry
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `horse_registry` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `horse_registry`.`horse` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `registration_no` VARCHAR(50) NOT NULL,
  `registered_name` VARCHAR(160) NOT NULL,
  `birth_date` DATE,
  `sex` ENUM('COLT','FILLY','HORSE','MARE','GELDING') NOT NULL,
  `breed` VARCHAR(80) NOT NULL,
  `color` VARCHAR(50),
  `sire_id` BIGINT UNSIGNED,
  `dam_id` BIGINT UNSIGNED,
  `country_of_birth` CHAR(2),
  `status` ENUM('PENDING','ACTIVE','RETIRED','DECEASED','SUSPENDED') NOT NULL DEFAULT 'PENDING',
  KEY `idx_horse_sire_id` (`sire_id`),
  CONSTRAINT `fk_horse_sire_id` FOREIGN KEY (`sire_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_horse_dam_id` (`dam_id`),
  CONSTRAINT `fk_horse_dam_id` FOREIGN KEY (`dam_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_horse_1` (`registration_no`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `horse_registry`.`horse_ownership` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `horse_id` BIGINT UNSIGNED NOT NULL,
  `owner_party_id` BIGINT UNSIGNED NOT NULL,
  `ownership_pct` DECIMAL(7,4) NOT NULL,
  `effective_from` DATE NOT NULL,
  `effective_to` DATE,
  KEY `idx_horse_ownership_horse_id` (`horse_id`),
  CONSTRAINT `fk_horse_ownership_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_horse_ownership_owner_party_id` (`owner_party_id`),
  CONSTRAINT `fk_horse_ownership_owner_party_id` FOREIGN KEY (`owner_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_horse_ownership_q1` (`horse_id`,`effective_from`,`effective_to`),
  CONSTRAINT `chk_horse_ownership_1` CHECK (`ownership_pct` > 0 AND `ownership_pct` <= 100),
  CONSTRAINT `chk_horse_ownership_2` CHECK (`effective_to` IS NULL OR `effective_to` >= `effective_from`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `horse_registry`.`horse_document` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `horse_id` BIGINT UNSIGNED NOT NULL,
  `document_type` VARCHAR(60) NOT NULL,
  `storage_uri` VARCHAR(1024) NOT NULL,
  `sha256` CHAR(64),
  `verified_at` DATETIME(6),
  `expires_on` DATE,
  KEY `idx_horse_document_horse_id` (`horse_id`),
  CONSTRAINT `fk_horse_document_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `horse_registry`.`horse_medical_record` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `horse_id` BIGINT UNSIGNED NOT NULL,
  `veterinarian_party_id` BIGINT UNSIGNED,
  `recorded_on` DATE NOT NULL,
  `record_type` VARCHAR(60) NOT NULL,
  `notes` TEXT,
  `withdrawal_until` DATETIME(6),
  KEY `idx_horse_medical_record_horse_id` (`horse_id`),
  CONSTRAINT `fk_horse_medical_record_horse_id` FOREIGN KEY (`horse_id`) REFERENCES `horse_registry`.`horse` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  KEY `idx_horse_medical_record_veterinarian_party_id` (`veterinarian_party_id`),
  CONSTRAINT `fk_horse_medical_record_veterinarian_party_id` FOREIGN KEY (`veterinarian_party_id`) REFERENCES `enterprise_core`.`party` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;
