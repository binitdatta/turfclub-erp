-- Turf Club ERP / MySQL 8.0.34+ / Extensions added in Stage 1
-- Apply AFTER 01..20.
--  1. Pedigree guard triggers (replaces chk_horse_1 / chk_horse_2 which MySQL rejects:
--     ERROR 3818 "Check constraint cannot refer to an auto-increment column").
--  2. reference_data schema  : key/value lookup domains maintained from every module UI.
--  3. integration schema     : transactional outbox for accounting events (module -> Finance GL).
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Pedigree guard
-- ---------------------------------------------------------------------------
DELIMITER $$
CREATE TRIGGER `horse_registry`.`trg_horse_pedigree_guard_ins` BEFORE INSERT ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  IF NEW.id IS NOT NULL AND NEW.id <> 0 AND (NEW.sire_id = NEW.id OR NEW.dam_id = NEW.id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A horse cannot be its own sire or dam';
  END IF;
  IF NEW.sire_id IS NOT NULL AND NEW.dam_id IS NOT NULL AND NEW.sire_id = NEW.dam_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sire and dam must be different horses';
  END IF;
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_pedigree_guard_upd` BEFORE UPDATE ON `horse_registry`.`horse` FOR EACH ROW
BEGIN
  IF NEW.sire_id = NEW.id OR NEW.dam_id = NEW.id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A horse cannot be its own sire or dam';
  END IF;
  IF NEW.sire_id IS NOT NULL AND NEW.dam_id IS NOT NULL AND NEW.sire_id = NEW.dam_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sire and dam must be different horses';
  END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------------
-- 2. reference_data
-- ---------------------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS `reference_data` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `reference_data`.`ref_domain` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `module_code` VARCHAR(40) NOT NULL,
  `domain_code` VARCHAR(60) NOT NULL,
  `name` VARCHAR(120) NOT NULL,
  `description` VARCHAR(250),
  `system_managed` BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE KEY `uq_ref_domain_1` (`domain_code`),
  KEY `idx_ref_domain_module` (`module_code`)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `reference_data`.`ref_value` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `domain_id` BIGINT UNSIGNED NOT NULL,
  `value_key` VARCHAR(60) NOT NULL,
  `value_label` VARCHAR(160) NOT NULL,
  `sort_order` INT NOT NULL DEFAULT 0,
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  KEY `idx_ref_value_domain_id` (`domain_id`),
  CONSTRAINT `fk_ref_value_domain_id` FOREIGN KEY (`domain_id`) REFERENCES `reference_data`.`ref_domain` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY `uq_ref_value_1` (`domain_id`,`value_key`)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- 3. integration (transactional outbox for accounting events)
--    A module writes its business rows AND an outbox row in ONE local transaction
--    (all schemas live on the same MySQL instance), then a relay posts the event to
--    the Finance GL service using the OAuth2 client-credentials grant.
-- ---------------------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS `integration` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `integration`.`accounting_event_outbox` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `event_uuid` CHAR(36) NOT NULL,
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `source_module` VARCHAR(50) NOT NULL,
  `event_code` VARCHAR(80) NOT NULL,
  `source_reference` VARCHAR(100) NOT NULL,
  `event_date` DATE NOT NULL,
  `currency` CHAR(3) NOT NULL,
  `amount` DECIMAL(19,4) NOT NULL,
  `party_id` BIGINT UNSIGNED,
  `description` VARCHAR(255),
  `status` ENUM('PENDING','SENT','POSTED','FAILED') NOT NULL DEFAULT 'PENDING',
  `attempts` INT UNSIGNED NOT NULL DEFAULT 0,
  `last_error` VARCHAR(1000),
  `journal_id` BIGINT UNSIGNED,
  `next_attempt_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  UNIQUE KEY `uq_accounting_event_outbox_1` (`event_uuid`),
  UNIQUE KEY `uq_accounting_event_outbox_2` (`entity_id`,`source_module`,`source_reference`),
  KEY `idx_accounting_event_outbox_status` (`status`,`next_attempt_at`),
  CONSTRAINT `fk_accounting_event_outbox_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_accounting_event_outbox_1` CHECK (`amount` > 0)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------------
-- Audit + version triggers for the new tables (same pattern as 17 / 18)
-- ---------------------------------------------------------------------------
DELIMITER $$
CREATE TRIGGER `reference_data`.`trg_ref_domain_version` BEFORE UPDATE ON `reference_data`.`ref_domain` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$
CREATE TRIGGER `reference_data`.`trg_ref_value_version` BEFORE UPDATE ON `reference_data`.`ref_value` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$
CREATE TRIGGER `integration`.`trg_accounting_event_outbox_version` BEFORE UPDATE ON `integration`.`accounting_event_outbox` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `reference_data`.`trg_ref_domain_insert_audit` AFTER INSERT ON `reference_data`.`ref_domain` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_domain',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
    JSON_OBJECT('id',NEW.id,'module_code',NEW.module_code,'domain_code',NEW.domain_code,'name',NEW.name,'description',NEW.description,'system_managed',NEW.system_managed,'version_no',NEW.version_no));
END$$
CREATE TRIGGER `reference_data`.`trg_ref_domain_update_audit` AFTER UPDATE ON `reference_data`.`ref_domain` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_domain',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'module_code',OLD.module_code,'domain_code',OLD.domain_code,'name',OLD.name,'description',OLD.description,'system_managed',OLD.system_managed,'version_no',OLD.version_no),
    JSON_OBJECT('id',NEW.id,'module_code',NEW.module_code,'domain_code',NEW.domain_code,'name',NEW.name,'description',NEW.description,'system_managed',NEW.system_managed,'version_no',NEW.version_no));
END$$
CREATE TRIGGER `reference_data`.`trg_ref_domain_delete_audit` AFTER DELETE ON `reference_data`.`ref_domain` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_domain',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'module_code',OLD.module_code,'domain_code',OLD.domain_code,'name',OLD.name,'version_no',OLD.version_no),NULL);
END$$
CREATE TRIGGER `reference_data`.`trg_ref_value_insert_audit` AFTER INSERT ON `reference_data`.`ref_value` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_value',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
    JSON_OBJECT('id',NEW.id,'domain_id',NEW.domain_id,'value_key',NEW.value_key,'value_label',NEW.value_label,'sort_order',NEW.sort_order,'active',NEW.active,'version_no',NEW.version_no));
END$$
CREATE TRIGGER `reference_data`.`trg_ref_value_update_audit` AFTER UPDATE ON `reference_data`.`ref_value` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_value',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'domain_id',OLD.domain_id,'value_key',OLD.value_key,'value_label',OLD.value_label,'sort_order',OLD.sort_order,'active',OLD.active,'version_no',OLD.version_no),
    JSON_OBJECT('id',NEW.id,'domain_id',NEW.domain_id,'value_key',NEW.value_key,'value_label',NEW.value_label,'sort_order',NEW.sort_order,'active',NEW.active,'version_no',NEW.version_no));
END$$
CREATE TRIGGER `reference_data`.`trg_ref_value_delete_audit` AFTER DELETE ON `reference_data`.`ref_value` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','ref_value',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'domain_id',OLD.domain_id,'value_key',OLD.value_key,'value_label',OLD.value_label,'version_no',OLD.version_no),NULL);
END$$
CREATE TRIGGER `integration`.`trg_accounting_event_outbox_insert_audit` AFTER INSERT ON `integration`.`accounting_event_outbox` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'integration','accounting_event_outbox',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
    JSON_OBJECT('id',NEW.id,'event_uuid',NEW.event_uuid,'entity_id',NEW.entity_id,'source_module',NEW.source_module,'event_code',NEW.event_code,'source_reference',NEW.source_reference,'amount',NEW.amount,'currency',NEW.currency,'status',NEW.status));
END$$
CREATE TRIGGER `integration`.`trg_accounting_event_outbox_update_audit` AFTER UPDATE ON `integration`.`accounting_event_outbox` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'integration','accounting_event_outbox',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'status',OLD.status,'attempts',OLD.attempts,'journal_id',OLD.journal_id),
    JSON_OBJECT('id',NEW.id,'status',NEW.status,'attempts',NEW.attempts,'journal_id',NEW.journal_id,'last_error',NEW.last_error));
END$$
DELIMITER ;
