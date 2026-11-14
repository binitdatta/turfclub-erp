-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 3 (Horse Registry + Jockeys / Owners / Trainers)
--   1. reference_data.fee_schedule (+ version / audit triggers) and seed fees
--   2. Database guards behind the application rules (defence in depth):
--        * horse_ownership         - one owner cannot overlap itself on a horse; shares in force
--                                    over the new row's period can never exceed 100 %
--        * horse_trainer_assignment - no overlapping assignments per horse
--        * jockey_contract          - no overlapping contracts per jockey and legal entity
--        * participant_license      - no overlapping ACTIVE licence of the same type per party
--   3. Demo data: 4 horses with pedigree, ownership, 6 licences, trainer assignments
-- Re-runnable: every object is dropped/recreated or guarded with NOT EXISTS.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Fee schedule - amounts each module charges (registration fee, licence fees ...)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `reference_data`.`fee_schedule` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `module_code` VARCHAR(40) NOT NULL,
  `fee_code` VARCHAR(60) NOT NULL,
  `description` VARCHAR(250),
  `currency` CHAR(3) NOT NULL,
  `amount` DECIMAL(18,2) NOT NULL,
  `active` BOOLEAN NOT NULL DEFAULT TRUE,
  UNIQUE KEY `uq_fee_schedule_1` (`entity_id`,`module_code`,`fee_code`),
  KEY `idx_fee_schedule_module` (`module_code`),
  CONSTRAINT `fk_fee_schedule_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_fee_schedule_1` CHECK (`amount` >= 0)
) ENGINE=InnoDB;

DROP TRIGGER IF EXISTS `reference_data`.`trg_fee_schedule_version`;
DROP TRIGGER IF EXISTS `reference_data`.`trg_fee_schedule_insert_audit`;
DROP TRIGGER IF EXISTS `reference_data`.`trg_fee_schedule_update_audit`;
DROP TRIGGER IF EXISTS `reference_data`.`trg_fee_schedule_delete_audit`;
DROP TRIGGER IF EXISTS `horse_registry`.`trg_horse_ownership_guard_ins`;
DROP TRIGGER IF EXISTS `horse_registry`.`trg_horse_ownership_guard_upd`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_horse_trainer_assignment_overlap_ins`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_horse_trainer_assignment_overlap_upd`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_jockey_contract_overlap_ins`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_jockey_contract_overlap_upd`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_participant_license_overlap_ins`;
DROP TRIGGER IF EXISTS `racing_participants`.`trg_participant_license_overlap_upd`;

DELIMITER $$

CREATE TRIGGER `reference_data`.`trg_fee_schedule_version` BEFORE UPDATE ON `reference_data`.`fee_schedule` FOR EACH ROW
BEGIN
  SET NEW.version_no = OLD.version_no + 1;
  SET NEW.updated_at = CURRENT_TIMESTAMP(6);
  SET NEW.updated_by = COALESCE(NULLIF(@app_actor,''),CURRENT_USER());
END$$

CREATE TRIGGER `reference_data`.`trg_fee_schedule_insert_audit` AFTER INSERT ON `reference_data`.`fee_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','fee_schedule',NEW.id,'INSERT',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,NULL,
    JSON_OBJECT('id',NEW.id,'entity_id',NEW.entity_id,'module_code',NEW.module_code,'fee_code',NEW.fee_code,'description',NEW.description,'currency',NEW.currency,'amount',NEW.amount,'active',NEW.active,'version_no',NEW.version_no));
END$$

CREATE TRIGGER `reference_data`.`trg_fee_schedule_update_audit` AFTER UPDATE ON `reference_data`.`fee_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','fee_schedule',OLD.id,'UPDATE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'entity_id',OLD.entity_id,'module_code',OLD.module_code,'fee_code',OLD.fee_code,'description',OLD.description,'currency',OLD.currency,'amount',OLD.amount,'active',OLD.active,'version_no',OLD.version_no),
    JSON_OBJECT('id',NEW.id,'entity_id',NEW.entity_id,'module_code',NEW.module_code,'fee_code',NEW.fee_code,'description',NEW.description,'currency',NEW.currency,'amount',NEW.amount,'active',NEW.active,'version_no',NEW.version_no));
END$$

CREATE TRIGGER `reference_data`.`trg_fee_schedule_delete_audit` AFTER DELETE ON `reference_data`.`fee_schedule` FOR EACH ROW
BEGIN
  INSERT INTO `audit_compliance`.`audit_event` (event_uuid,schema_name,table_name,record_id,action,actor,request_id,before_json,after_json)
  VALUES (UUID(),'reference_data','fee_schedule',OLD.id,'DELETE',COALESCE(NULLIF(@app_actor,''),CURRENT_USER()),@request_id,
    JSON_OBJECT('id',OLD.id,'module_code',OLD.module_code,'fee_code',OLD.fee_code,'amount',OLD.amount,'version_no',OLD.version_no),NULL);
END$$

-- ---------------------------------------------------------------------------
-- 2a. Ownership guard. The application writes a whole structure for an effective date under
--     SELECT ... FOR UPDATE on the horse row; these triggers stop anything else from breaking it.
-- ---------------------------------------------------------------------------
CREATE TRIGGER `horse_registry`.`trg_horse_ownership_guard_ins` BEFORE INSERT ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  DECLARE v_same_owner INT DEFAULT 0;
  DECLARE v_total DECIMAL(9,4) DEFAULT 0;
  SELECT COUNT(*) INTO v_same_owner FROM `horse_registry`.`horse_ownership` o
   WHERE o.horse_id = NEW.horse_id AND o.owner_party_id = NEW.owner_party_id
     AND o.effective_from <= COALESCE(NEW.effective_to,'9999-12-31')
     AND NEW.effective_from <= COALESCE(o.effective_to,'9999-12-31');
  IF v_same_owner > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Owner already holds a share of this horse in an overlapping period';
  END IF;
  SELECT COALESCE(SUM(o.ownership_pct),0) INTO v_total FROM `horse_registry`.`horse_ownership` o
   WHERE o.horse_id = NEW.horse_id
     AND o.effective_from <= COALESCE(NEW.effective_to,'9999-12-31')
     AND NEW.effective_from <= COALESCE(o.effective_to,'9999-12-31');
  IF v_total + NEW.ownership_pct > 100 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ownership shares in force would exceed 100 percent';
  END IF;
END$$

CREATE TRIGGER `horse_registry`.`trg_horse_ownership_guard_upd` BEFORE UPDATE ON `horse_registry`.`horse_ownership` FOR EACH ROW
BEGIN
  DECLARE v_same_owner INT DEFAULT 0;
  DECLARE v_total DECIMAL(9,4) DEFAULT 0;
  IF NEW.horse_id <> OLD.horse_id OR NEW.owner_party_id <> OLD.owner_party_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Horse and owner of an ownership record cannot be changed';
  END IF;
  SELECT COUNT(*) INTO v_same_owner FROM `horse_registry`.`horse_ownership` o
   WHERE o.id <> OLD.id AND o.horse_id = NEW.horse_id AND o.owner_party_id = NEW.owner_party_id
     AND o.effective_from <= COALESCE(NEW.effective_to,'9999-12-31')
     AND NEW.effective_from <= COALESCE(o.effective_to,'9999-12-31');
  IF v_same_owner > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Owner already holds a share of this horse in an overlapping period';
  END IF;
  IF NEW.ownership_pct > OLD.ownership_pct OR NEW.effective_from < OLD.effective_from
     OR COALESCE(NEW.effective_to,'9999-12-31') > COALESCE(OLD.effective_to,'9999-12-31') THEN
    SELECT COALESCE(SUM(o.ownership_pct),0) INTO v_total FROM `horse_registry`.`horse_ownership` o
     WHERE o.id <> OLD.id AND o.horse_id = NEW.horse_id
       AND o.effective_from <= COALESCE(NEW.effective_to,'9999-12-31')
       AND NEW.effective_from <= COALESCE(o.effective_to,'9999-12-31');
    IF v_total + NEW.ownership_pct > 100 THEN
      SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Ownership shares in force would exceed 100 percent';
    END IF;
  END IF;
END$$

-- ---------------------------------------------------------------------------
-- 2b. Trainer assignment: one trainer per horse at a time
-- ---------------------------------------------------------------------------
CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_overlap_ins` BEFORE INSERT ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `racing_participants`.`horse_trainer_assignment` a
              WHERE a.horse_id = NEW.horse_id
                AND a.start_date <= COALESCE(NEW.end_date,'9999-12-31')
                AND NEW.start_date <= COALESCE(a.end_date,'9999-12-31')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Horse already has a trainer assigned in an overlapping period';
  END IF;
END$$

CREATE TRIGGER `racing_participants`.`trg_horse_trainer_assignment_overlap_upd` BEFORE UPDATE ON `racing_participants`.`horse_trainer_assignment` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `racing_participants`.`horse_trainer_assignment` a
              WHERE a.id <> OLD.id AND a.horse_id = NEW.horse_id
                AND a.start_date <= COALESCE(NEW.end_date,'9999-12-31')
                AND NEW.start_date <= COALESCE(a.end_date,'9999-12-31')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Horse already has a trainer assigned in an overlapping period';
  END IF;
END$$

-- ---------------------------------------------------------------------------
-- 2c. Jockey contract: one contract per jockey and legal entity at a time
-- ---------------------------------------------------------------------------
CREATE TRIGGER `racing_participants`.`trg_jockey_contract_overlap_ins` BEFORE INSERT ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  IF NEW.end_date IS NOT NULL AND NEW.end_date < NEW.start_date THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Contract end date is before its start date';
  END IF;
  IF EXISTS (SELECT 1 FROM `racing_participants`.`jockey_contract` c
              WHERE c.jockey_party_id = NEW.jockey_party_id AND c.entity_id = NEW.entity_id
                AND c.start_date <= COALESCE(NEW.end_date,'9999-12-31')
                AND NEW.start_date <= COALESCE(c.end_date,'9999-12-31')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Jockey already has a contract with this entity in an overlapping period';
  END IF;
END$$

CREATE TRIGGER `racing_participants`.`trg_jockey_contract_overlap_upd` BEFORE UPDATE ON `racing_participants`.`jockey_contract` FOR EACH ROW
BEGIN
  IF NEW.end_date IS NOT NULL AND NEW.end_date < NEW.start_date THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Contract end date is before its start date';
  END IF;
  IF EXISTS (SELECT 1 FROM `racing_participants`.`jockey_contract` c
              WHERE c.id <> OLD.id AND c.jockey_party_id = NEW.jockey_party_id AND c.entity_id = NEW.entity_id
                AND c.start_date <= COALESCE(NEW.end_date,'9999-12-31')
                AND NEW.start_date <= COALESCE(c.end_date,'9999-12-31')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Jockey already has a contract with this entity in an overlapping period';
  END IF;
END$$

-- ---------------------------------------------------------------------------
-- 2d. Licences: no two ACTIVE licences of the same type for one party over the same dates
-- ---------------------------------------------------------------------------
CREATE TRIGGER `racing_participants`.`trg_participant_license_overlap_ins` BEFORE INSERT ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  IF NEW.status = 'ACTIVE' AND EXISTS (
       SELECT 1 FROM `racing_participants`.`participant_license` l
        WHERE l.party_id = NEW.party_id AND l.license_type = NEW.license_type AND l.status = 'ACTIVE'
          AND l.valid_from <= NEW.valid_to AND NEW.valid_from <= l.valid_to) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Party already holds an active licence of this type for overlapping dates';
  END IF;
END$$

CREATE TRIGGER `racing_participants`.`trg_participant_license_overlap_upd` BEFORE UPDATE ON `racing_participants`.`participant_license` FOR EACH ROW
BEGIN
  IF NEW.status = 'ACTIVE' AND EXISTS (
       SELECT 1 FROM `racing_participants`.`participant_license` l
        WHERE l.id <> OLD.id AND l.party_id = NEW.party_id AND l.license_type = NEW.license_type AND l.status = 'ACTIVE'
          AND l.valid_from <= NEW.valid_to AND NEW.valid_from <= l.valid_to) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Party already holds an active licence of this type for overlapping dates';
  END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- Seed fees (legal entity RSTC)
-- ---------------------------------------------------------------------------
INSERT INTO `reference_data`.`fee_schedule` (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT le.id, f.module_code, f.fee_code, f.description, 'USD', f.amount, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (
  SELECT 'HORSE' AS module_code, 'REGISTRATION_FEE' AS fee_code, 'Horse registration (charged on first activation)' AS description, 500.00 AS amount
  UNION ALL SELECT 'PARTICIPANT', 'LICENCE_JOCKEY',   'Jockey licence fee',   250.00
  UNION ALL SELECT 'PARTICIPANT', 'LICENCE_TRAINER',  'Trainer licence fee',  300.00
  UNION ALL SELECT 'PARTICIPANT', 'LICENCE_OWNER',    'Owner licence fee',    150.00
  UNION ALL SELECT 'PARTICIPANT', 'LICENCE_OFFICIAL', 'Race official licence fee', 100.00
) f
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM `reference_data`.`fee_schedule` x
                   WHERE x.entity_id = le.id AND x.module_code = f.module_code AND x.fee_code = f.fee_code);

-- ---------------------------------------------------------------------------
-- 3. Demo data
-- ---------------------------------------------------------------------------
-- second owner for a shared horse
INSERT INTO enterprise_core.party (party_type, display_name, external_ref, email, phone, status, created_by, updated_by)
SELECT 'PERSON', 'Evelyn Hart', 'OWN-0002', 'evelyn.hart@example.com', '+1-312-555-0142', 'ACTIVE', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.party WHERE external_ref = 'OWN-0002');

-- horses: parents first so the pedigree guard and FKs are satisfied
INSERT INTO horse_registry.horse (registration_no, registered_name, birth_date, sex, breed, color, country_of_birth, status, created_by, updated_by)
SELECT 'RSTC-H-0001', 'Northern Star', '2015-03-10', 'HORSE', 'THOROUGHBRED', 'BAY', 'US', 'ACTIVE', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM horse_registry.horse WHERE registration_no = 'RSTC-H-0001');

INSERT INTO horse_registry.horse (registration_no, registered_name, birth_date, sex, breed, color, country_of_birth, status, created_by, updated_by)
SELECT 'RSTC-H-0002', 'Midnight Rose', '2016-04-02', 'MARE', 'THOROUGHBRED', 'BLACK', 'IE', 'ACTIVE', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM horse_registry.horse WHERE registration_no = 'RSTC-H-0002');

INSERT INTO horse_registry.horse (registration_no, registered_name, birth_date, sex, breed, color, country_of_birth, sire_id, dam_id, status, created_by, updated_by)
SELECT 'RSTC-H-0003', 'Thunder Road', '2023-02-14', 'COLT', 'THOROUGHBRED', 'BAY', 'US', s.id, d.id, 'ACTIVE', 'seed-script', 'seed-script'
FROM horse_registry.horse s, horse_registry.horse d
WHERE s.registration_no = 'RSTC-H-0001' AND d.registration_no = 'RSTC-H-0002'
  AND NOT EXISTS (SELECT 1 FROM horse_registry.horse WHERE registration_no = 'RSTC-H-0003');

-- left PENDING with no owners: use it to try "Activate" (refused until ownership totals 100 %)
INSERT INTO horse_registry.horse (registration_no, registered_name, birth_date, sex, breed, color, country_of_birth, status, created_by, updated_by)
SELECT 'RSTC-H-0004', 'Silver Belle', '2019-05-21', 'MARE', 'THOROUGHBRED', 'GREY', 'GB', 'PENDING', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM horse_registry.horse WHERE registration_no = 'RSTC-H-0004');

-- ownership: Northern Star and Thunder Road 100 % Blue Ridge; Midnight Rose 60 / 40
INSERT INTO horse_registry.horse_ownership (horse_id, owner_party_id, ownership_pct, effective_from, created_by, updated_by)
SELECT h.id, p.id, o.pct, o.eff, 'seed-script', 'seed-script'
FROM (
  SELECT 'RSTC-H-0001' AS reg, 'OWN-0001' AS owner, 100.0000 AS pct, DATE '2020-01-01' AS eff
  UNION ALL SELECT 'RSTC-H-0002', 'OWN-0001', 60.0000, DATE '2021-06-01'
  UNION ALL SELECT 'RSTC-H-0002', 'OWN-0002', 40.0000, DATE '2021-06-01'
  UNION ALL SELECT 'RSTC-H-0003', 'OWN-0001', 100.0000, DATE '2025-01-01'
) o
JOIN horse_registry.horse h ON h.registration_no = o.reg
JOIN enterprise_core.party p ON p.external_ref = o.owner
WHERE NOT EXISTS (SELECT 1 FROM horse_registry.horse_ownership x WHERE x.horse_id = h.id);

-- licences (Declan's expires within 30 days of the build date -> "expiring soon" grid)
INSERT INTO racing_participants.participant_license (party_id, license_type, license_no, issuing_authority, valid_from, valid_to, status, created_by, updated_by)
SELECT p.id, l.ltype, l.lno, l.auth, l.vfrom, l.vto, 'ACTIVE', 'seed-script', 'seed-script'
FROM (
  SELECT 'JKY-0001' AS ref, 'JOCKEY' AS ltype, 'JL-2026-0001' AS lno, 'STATE_RACING_BOARD' AS auth, DATE '2026-01-01' AS vfrom, DATE '2026-12-31' AS vto
  UNION ALL SELECT 'JKY-0002', 'JOCKEY',   'NJC-55102',     'NATIONAL_JOCKEY_CLUB', DATE '2025-11-16', DATE '2026-11-15'
  UNION ALL SELECT 'TRN-0001', 'TRAINER',  'TL-2026-0007',  'STATE_RACING_BOARD',   DATE '2026-01-01', DATE '2027-06-30'
  UNION ALL SELECT 'OWN-0001', 'OWNER',    'OWN-2026-0001', 'RSTC_STEWARDS',        DATE '2026-01-01', DATE '2026-12-31'
  UNION ALL SELECT 'OWN-0002', 'OWNER',    'OWN-2026-0002', 'RSTC_STEWARDS',        DATE '2026-01-01', DATE '2026-12-31'
  UNION ALL SELECT 'EMP-0002', 'OFFICIAL', 'OFF-2026-0001', 'RSTC_STEWARDS',        DATE '2026-01-01', DATE '2026-12-31'
) l
JOIN enterprise_core.party p ON p.external_ref = l.ref
WHERE NOT EXISTS (SELECT 1 FROM racing_participants.participant_license x
                   WHERE x.issuing_authority = l.auth AND x.license_no = l.lno);

-- Hannah Whitfield trains all three active horses
INSERT INTO racing_participants.horse_trainer_assignment (horse_id, trainer_party_id, start_date, created_by, updated_by)
SELECT h.id, t.id, DATE '2026-01-01', 'seed-script', 'seed-script'
FROM horse_registry.horse h
JOIN enterprise_core.party t ON t.external_ref = 'TRN-0001'
WHERE h.registration_no IN ('RSTC-H-0001','RSTC-H-0002','RSTC-H-0003')
  AND NOT EXISTS (SELECT 1 FROM racing_participants.horse_trainer_assignment x WHERE x.horse_id = h.id);

SELECT 'Stage 3 applied' AS result,
       (SELECT COUNT(*) FROM reference_data.fee_schedule) AS fees,
       (SELECT COUNT(*) FROM horse_registry.horse) AS horses,
       (SELECT COUNT(*) FROM horse_registry.horse_ownership) AS ownership_rows,
       (SELECT COUNT(*) FROM racing_participants.participant_license) AS licences,
       (SELECT COUNT(*) FROM racing_participants.horse_trainer_assignment) AS trainer_assignments;
