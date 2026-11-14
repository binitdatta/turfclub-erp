-- Turf Club ERP / Stage 2 - General Ledger controls. Apply AFTER 22.
--  1. Journal reversal: guard trigger now allows POSTED -> REVERSED once a POSTED reversal exists;
--     new procedure financial_gl.reverse_journal does the whole reversal atomically.
--  2. Fiscal period overlap prevention (per legal entity).
--  3. v_trial_balance includes REVERSED journals (the original and its reversal must both count,
--     otherwise a reversal shows up alone and the trial balance is wrong).
--  4. integration.document_sequence - gap-tolerant document numbering used by every module.
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------------
-- 1. Reversal support
-- ---------------------------------------------------------------------------
DROP TRIGGER IF EXISTS `financial_gl`.`trg_journal_posted_guard`;

DELIMITER $$
CREATE TRIGGER `financial_gl`.`trg_journal_posted_guard` BEFORE UPDATE ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
  IF OLD.status = 'POSTED' AND NEW.status = 'REVERSED'
     AND NEW.entity_id = OLD.entity_id AND NEW.period_id = OLD.period_id
     AND NEW.journal_date = OLD.journal_date AND NEW.currency = OLD.currency
     AND EXISTS (SELECT 1 FROM `financial_gl`.`journal` r WHERE r.reversal_of_id = OLD.id AND r.status = 'POSTED') THEN
    SET NEW.status = 'REVERSED';   -- the only permitted change to a posted journal
  ELSEIF OLD.status IN ('POSTED','REVERSED') AND (NEW.status <> OLD.status OR NEW.entity_id <> OLD.entity_id
         OR NEW.period_id <> OLD.period_id OR NEW.journal_date <> OLD.journal_date OR NEW.currency <> OLD.currency) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Posted journals are immutable - reverse them instead';
  END IF;
END$$

CREATE PROCEDURE `financial_gl`.`reverse_journal`(IN p_journal_id BIGINT UNSIGNED, IN p_reversal_date DATE,
                                                  IN p_journal_no VARCHAR(70), IN p_actor VARCHAR(128),
                                                  OUT p_reversal_id BIGINT UNSIGNED)
BEGIN
  DECLARE v_status VARCHAR(20);
  DECLARE v_entity BIGINT UNSIGNED;
  DECLARE v_currency CHAR(3);
  DECLARE v_module VARCHAR(50);
  DECLARE v_ref VARCHAR(100);
  DECLARE v_period BIGINT UNSIGNED;
  DECLARE v_period_status VARCHAR(20);
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;

  START TRANSACTION;
  SELECT status, entity_id, currency, source_module, source_reference
    INTO v_status, v_entity, v_currency, v_module, v_ref
    FROM `financial_gl`.`journal` WHERE id = p_journal_id FOR UPDATE;
  IF v_status IS NULL OR v_status <> 'POSTED' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only a POSTED journal can be reversed';
  END IF;
  IF EXISTS (SELECT 1 FROM `financial_gl`.`journal` WHERE reversal_of_id = p_journal_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Journal has already been reversed';
  END IF;
  SELECT id, status INTO v_period, v_period_status FROM `financial_gl`.`fiscal_period`
   WHERE entity_id = v_entity AND p_reversal_date BETWEEN start_date AND end_date LIMIT 1;
  IF v_period IS NULL OR v_period_status <> 'OPEN' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'No OPEN fiscal period covers the reversal date';
  END IF;

  SET @app_actor = p_actor;
  INSERT INTO `financial_gl`.`journal` (entity_id, period_id, journal_no, journal_date, currency, source_module,
                                        source_reference, status, reversal_of_id, created_by, updated_by)
  VALUES (v_entity, v_period, p_journal_no, p_reversal_date, v_currency, v_module,
          LEFT(CONCAT('REV:', v_ref), 100), 'DRAFT', p_journal_id, p_actor, p_actor);
  SET p_reversal_id = LAST_INSERT_ID();

  INSERT INTO `financial_gl`.`journal_line` (journal_id, line_no, account_id, description, debit, credit, party_id, created_by, updated_by)
  SELECT p_reversal_id, l.line_no, l.account_id, LEFT(CONCAT('Reversal: ', COALESCE(l.description, '')), 255),
         l.credit, l.debit, l.party_id, p_actor, p_actor
    FROM `financial_gl`.`journal_line` l WHERE l.journal_id = p_journal_id;

  UPDATE `financial_gl`.`journal` SET status = 'POSTED', posted_at = CURRENT_TIMESTAMP(6) WHERE id = p_reversal_id;
  UPDATE `financial_gl`.`journal` SET status = 'REVERSED' WHERE id = p_journal_id;
  COMMIT;
END$$

-- ---------------------------------------------------------------------------
-- 2. Fiscal periods may not overlap within a legal entity
-- ---------------------------------------------------------------------------
CREATE TRIGGER `financial_gl`.`trg_fiscal_period_overlap_ins` BEFORE INSERT ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `financial_gl`.`fiscal_period` p
              WHERE p.entity_id = NEW.entity_id AND NEW.start_date <= p.end_date AND NEW.end_date >= p.start_date) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Fiscal period overlaps an existing period of this entity';
  END IF;
END$$

CREATE TRIGGER `financial_gl`.`trg_fiscal_period_overlap_upd` BEFORE UPDATE ON `financial_gl`.`fiscal_period` FOR EACH ROW
BEGIN
  IF EXISTS (SELECT 1 FROM `financial_gl`.`fiscal_period` p
              WHERE p.entity_id = NEW.entity_id AND p.id <> NEW.id
                AND NEW.start_date <= p.end_date AND NEW.end_date >= p.start_date) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Fiscal period overlaps an existing period of this entity';
  END IF;
END$$
DELIMITER ;

-- ---------------------------------------------------------------------------
-- 3. Trial balance must include reversed journals
-- ---------------------------------------------------------------------------
CREATE OR REPLACE VIEW `financial_gl`.`v_trial_balance` AS
SELECT j.entity_id, j.currency, l.account_id, a.account_code, a.name AS account_name,
       SUM(l.debit) AS total_debits, SUM(l.credit) AS total_credits, SUM(l.debit - l.credit) AS debit_minus_credit
FROM `financial_gl`.`journal_line` l
JOIN `financial_gl`.`journal` j ON j.id = l.journal_id
JOIN `financial_gl`.`gl_account` a ON a.id = l.account_id
WHERE j.status IN ('POSTED', 'REVERSED')
GROUP BY j.entity_id, j.currency, l.account_id, a.account_code, a.name;

-- ---------------------------------------------------------------------------
-- 4. Document numbering (JNL-2026-000001, PO-2026-000042, ...)
--    Numbers are taken in their own short transaction, so a rolled-back business
--    transaction leaves a gap - acceptable for internal documents, not for tax invoices.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `integration`.`document_sequence` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `created_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `created_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `updated_at` DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` VARCHAR(128) NOT NULL DEFAULT 'system',
  `version_no` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  `entity_id` BIGINT UNSIGNED NOT NULL,
  `sequence_code` VARCHAR(40) NOT NULL,
  `next_value` BIGINT UNSIGNED NOT NULL DEFAULT 1,
  UNIQUE KEY `uq_document_sequence_1` (`entity_id`, `sequence_code`),
  CONSTRAINT `fk_document_sequence_entity_id` FOREIGN KEY (`entity_id`) REFERENCES `enterprise_core`.`legal_entity` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_document_sequence_1` CHECK (`next_value` > 0)
) ENGINE=InnoDB;
