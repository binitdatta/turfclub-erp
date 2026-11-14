-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 4 (Race Operations)
--   1. Fee RACING / ENTRY_FEE, posting rules RACING / PURSE_COMMITMENT and PURSE_RELEASE,
--      event codes in the ACCOUNTING_EVENT_CODE reference domain
--   2. Guard triggers:
--        * race_meeting - one live (not CANCELLED) meeting per venue and day
--        * race         - two races of a meeting cannot start at the same time
--        * race_entry   - a horse runs at most once per race day (scratched entries excepted)
--        * race_result  - certified results (official_at set) can no longer be changed or deleted
--   3. Demo: a PLANNED meeting at MAIN on the Saturday 7-13 days from today, three races, one entry, one steward
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Finance configuration
-- ---------------------------------------------------------------------------
INSERT INTO reference_data.fee_schedule (entity_id, module_code, fee_code, description, currency, amount, created_by, updated_by)
SELECT le.id, 'RACING', 'ENTRY_FEE', 'Race entry fee per runner (charged to the main owner)', 'USD', 150.00, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM reference_data.fee_schedule f WHERE f.entity_id = le.id AND f.module_code = 'RACING' AND f.fee_code = 'ENTRY_FEE');

-- purse committed when a race is declared (Dr purse expense / Cr prize money payable), released if it is cancelled
INSERT INTO financial_gl.posting_rule (entity_id, source_module, event_code, debit_account_id, credit_account_id, active, created_by, updated_by)
SELECT le.id, 'RACING', r.event_code, d.id, c.id, TRUE, 'seed-script', 'seed-script'
FROM enterprise_core.legal_entity le
JOIN (SELECT 'PURSE_COMMITMENT' AS event_code, '5100' AS dr, '2300' AS cr
      UNION ALL SELECT 'PURSE_RELEASE', '2300', '5100') r
JOIN financial_gl.gl_account d ON d.entity_id = le.id AND d.account_code = r.dr
JOIN financial_gl.gl_account c ON c.entity_id = le.id AND c.account_code = r.cr
WHERE le.code = 'RSTC'
  AND NOT EXISTS (SELECT 1 FROM financial_gl.posting_rule p
                   WHERE p.entity_id = le.id AND p.source_module = 'RACING' AND p.event_code = r.event_code);

INSERT INTO reference_data.ref_value (domain_id, value_key, value_label, sort_order, active, created_by, updated_by)
SELECT d.id, v.k, v.l, (SELECT COALESCE(MAX(x.sort_order), 0) FROM reference_data.ref_value x WHERE x.domain_id = d.id) + v.o,
       TRUE, 'seed-script', 'seed-script'
FROM reference_data.ref_domain d
JOIN (SELECT 'PURSE_COMMITMENT' AS k, 'Purse committed (race declared)' AS l, 10 AS o
      UNION ALL SELECT 'PURSE_RELEASE', 'Purse released (declared race cancelled)', 20) v
WHERE d.domain_code = 'ACCOUNTING_EVENT_CODE'
  AND NOT EXISTS (SELECT 1 FROM reference_data.ref_value y WHERE y.domain_id = d.id AND y.value_key = v.k);

-- ---------------------------------------------------------------------------
-- 2. Guard triggers
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_meeting_day_ins`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_meeting_day_upd`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_start_ins`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_start_upd`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_entry_one_run_ins`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_entry_one_run_upd`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_result_official_upd`;
DROP TRIGGER IF EXISTS `racing_operations`.`trg_race_result_official_del`;

DELIMITER $$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_day_ins` BEFORE INSERT ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  IF NEW.status <> 'CANCELLED' AND EXISTS (SELECT 1 FROM `racing_operations`.`race_meeting` m
       WHERE m.venue_id = NEW.venue_id AND m.meeting_date = NEW.meeting_date AND m.status <> 'CANCELLED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The venue already has a race meeting on this date';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_meeting_day_upd` BEFORE UPDATE ON `racing_operations`.`race_meeting` FOR EACH ROW
BEGIN
  IF NEW.status <> 'CANCELLED' AND EXISTS (SELECT 1 FROM `racing_operations`.`race_meeting` m
       WHERE m.id <> OLD.id AND m.venue_id = NEW.venue_id AND m.meeting_date = NEW.meeting_date AND m.status <> 'CANCELLED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The venue already has a race meeting on this date';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_start_ins` BEFORE INSERT ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  IF NEW.status <> 'CANCELLED' AND EXISTS (SELECT 1 FROM `racing_operations`.`race` r
       WHERE r.meeting_id = NEW.meeting_id AND r.scheduled_start = NEW.scheduled_start AND r.status <> 'CANCELLED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Another race of this meeting starts at the same time';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_start_upd` BEFORE UPDATE ON `racing_operations`.`race` FOR EACH ROW
BEGIN
  IF NEW.status <> 'CANCELLED' AND EXISTS (SELECT 1 FROM `racing_operations`.`race` r
       WHERE r.id <> OLD.id AND r.meeting_id = NEW.meeting_id AND r.scheduled_start = NEW.scheduled_start AND r.status <> 'CANCELLED') THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Another race of this meeting starts at the same time';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_one_run_ins` BEFORE INSERT ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  IF NEW.status <> 'SCRATCHED' AND EXISTS (
       SELECT 1 FROM `racing_operations`.`race_entry` e
         JOIN `racing_operations`.`race` r ON r.id = e.race_id
         JOIN `racing_operations`.`race_meeting` m ON m.id = r.meeting_id
         JOIN `racing_operations`.`race` nr ON nr.id = NEW.race_id
         JOIN `racing_operations`.`race_meeting` nm ON nm.id = nr.meeting_id
        WHERE e.horse_id = NEW.horse_id AND e.status <> 'SCRATCHED' AND r.status <> 'CANCELLED'
          AND m.meeting_date = nm.meeting_date) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The horse already has an entry on this race day';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_entry_one_run_upd` BEFORE UPDATE ON `racing_operations`.`race_entry` FOR EACH ROW
BEGIN
  IF NEW.horse_id <> OLD.horse_id OR NEW.race_id <> OLD.race_id THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Horse and race of an entry cannot be changed - scratch it and enter again';
  END IF;
  IF OLD.status = 'SCRATCHED' AND NEW.status <> 'SCRATCHED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A scratched entry cannot be reinstated - enter the horse again';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_official_upd` BEFORE UPDATE ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  IF OLD.official_at IS NOT NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Official results cannot be changed';
  END IF;
END$$

CREATE TRIGGER `racing_operations`.`trg_race_result_official_del` BEFORE DELETE ON `racing_operations`.`race_result` FOR EACH ROW
BEGIN
  IF OLD.official_at IS NOT NULL THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Official results cannot be deleted';
  END IF;
END$$

DELIMITER ;

-- ---------------------------------------------------------------------------
-- 3. Demo meeting: Saturday 7-13 days from today at MAIN (calendar day opened if missing)
-- ---------------------------------------------------------------------------
SET @demo_date = DATE_ADD(CURDATE(), INTERVAL ((5 - WEEKDAY(CURDATE()) + 7) % 7) + 7 DAY);
SET @venue = (SELECT id FROM enterprise_core.venue WHERE code = 'MAIN');

INSERT INTO enterprise_core.business_calendar (venue_id, business_date, is_open, notes, created_by, updated_by)
SELECT @venue, @demo_date, TRUE, 'Race day (Stage 4 demo)', 'seed-script', 'seed-script'
WHERE NOT EXISTS (SELECT 1 FROM enterprise_core.business_calendar WHERE venue_id = @venue AND business_date = @demo_date);
UPDATE enterprise_core.business_calendar SET is_open = TRUE, notes = COALESCE(notes, 'Race day (Stage 4 demo)')
 WHERE venue_id = @venue AND business_date = @demo_date AND is_open = FALSE;

-- only when the database has no meeting yet (keeps re-runs and user data untouched)
SET @seed = (SELECT COUNT(*) = 0 FROM racing_operations.race_meeting);

INSERT INTO racing_operations.race_meeting (venue_id, meeting_code, meeting_date, status, created_by, updated_by)
SELECT @venue, CONCAT('MAIN-', DATE_FORMAT(@demo_date, '%Y%m%d')), @demo_date, 'PLANNED', 'seed-script', 'seed-script'
WHERE @seed;
SET @meeting = (SELECT id FROM racing_operations.race_meeting WHERE venue_id = @venue AND meeting_date = @demo_date AND status <> 'CANCELLED');

INSERT INTO racing_operations.race (meeting_id, race_no, race_name, scheduled_start, distance_m, surface, purse_amount, status, created_by, updated_by)
SELECT @meeting, r.no, r.nm, TIMESTAMP(@demo_date, r.st), r.dist, r.surf, r.purse, 'SCHEDULED', 'seed-script', 'seed-script'
FROM (SELECT 1 AS no, 'Prairie Feed Maiden Plate' AS nm, '13:00:00' AS st, 1200 AS dist, 'TURF' AS surf, 25000.00 AS purse
      UNION ALL SELECT 2, 'Lakeshore Allowance', '13:35:00', 1600, 'DIRT', 40000.00
      UNION ALL SELECT 3, 'Rollingstone Stakes', '14:10:00', 2000, 'TURF', 100000.00) r
WHERE @seed AND @meeting IS NOT NULL;

INSERT INTO racing_operations.race_entry (race_id, horse_id, jockey_party_id, trainer_party_id, saddlecloth_no, carried_weight_kg, status, created_by, updated_by)
SELECT r.id, h.id, j.id, t.id, 1, 57.00, 'ENTERED', 'seed-script', 'seed-script'
FROM racing_operations.race r
JOIN horse_registry.horse h ON h.registration_no = 'RSTC-H-0003'
JOIN enterprise_core.party j ON j.external_ref = 'JKY-0001'
JOIN enterprise_core.party t ON t.external_ref = 'TRN-0001'
WHERE @seed AND r.meeting_id = @meeting AND r.race_no = 3;

INSERT INTO racing_operations.race_official (race_id, official_party_id, role_code, created_by, updated_by)
SELECT r.id, p.id, 'STEWARD', 'seed-script', 'seed-script'
FROM racing_operations.race r JOIN enterprise_core.party p ON p.external_ref = 'EMP-0002'
WHERE @seed AND r.meeting_id = @meeting AND r.race_no = 3;

SELECT 'Stage 4 applied' AS result, @demo_date AS demo_race_day,
       (SELECT COUNT(*) FROM racing_operations.race_meeting) AS meetings,
       (SELECT COUNT(*) FROM racing_operations.race) AS races,
       (SELECT COUNT(*) FROM racing_operations.race_entry) AS entries,
       (SELECT COUNT(*) FROM financial_gl.posting_rule WHERE source_module = 'RACING') AS racing_rules;
