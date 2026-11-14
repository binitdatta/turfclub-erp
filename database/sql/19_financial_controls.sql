-- Transactional GL posting with locking, fiscal period control and balance validation.
DELIMITER $$
CREATE PROCEDURE `financial_gl`.`post_journal`(IN p_journal_id BIGINT UNSIGNED, IN p_actor VARCHAR(128))
BEGIN
 DECLARE v_status VARCHAR(20);
 DECLARE v_period_status VARCHAR(20);
 DECLARE v_period_entity BIGINT UNSIGNED;
 DECLARE v_entity BIGINT UNSIGNED;
 DECLARE v_journal_date DATE;
 DECLARE v_start DATE;
 DECLARE v_end DATE;
 DECLARE v_debit DECIMAL(24,4);
 DECLARE v_credit DECIMAL(24,4);
 DECLARE v_count INT;
 DECLARE v_invalid INT;
 DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
 START TRANSACTION;
 SELECT j.status,j.entity_id,j.journal_date,p.status,p.entity_id,p.start_date,p.end_date
 INTO v_status,v_entity,v_journal_date,v_period_status,v_period_entity,v_start,v_end
 FROM `financial_gl`.`journal` j JOIN `financial_gl`.`fiscal_period` p ON p.id=j.period_id
 WHERE j.id=p_journal_id FOR UPDATE;
 IF v_status IS NULL OR v_status <> 'DRAFT' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Journal must be DRAFT'; END IF;
 IF v_period_status <> 'OPEN' OR v_period_entity <> v_entity OR v_journal_date NOT BETWEEN v_start AND v_end THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid or closed accounting period'; END IF;
 SELECT COALESCE(SUM(l.debit),0),COALESCE(SUM(l.credit),0),COUNT(*),
 COALESCE(SUM(CASE WHEN a.entity_id <> v_entity OR a.allow_posting=0 OR a.active=0 THEN 1 ELSE 0 END),0)
 INTO v_debit,v_credit,v_count,v_invalid
 FROM `financial_gl`.`journal_line` l JOIN `financial_gl`.`gl_account` a ON a.id=l.account_id WHERE l.journal_id=p_journal_id;
 IF v_count < 2 OR v_debit <> v_credit OR v_debit <= 0 OR v_invalid > 0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Unbalanced journal or invalid account'; END IF;
 SET @app_actor=p_actor;
 UPDATE `financial_gl`.`journal` SET status='POSTED',posted_at=CURRENT_TIMESTAMP(6) WHERE id=p_journal_id;
 COMMIT;
END$$
-- Do not permit mutation of posted journal headers or lines. Reverse with a new journal.
CREATE TRIGGER `financial_gl`.`trg_journal_posted_guard` BEFORE UPDATE ON `financial_gl`.`journal` FOR EACH ROW
BEGIN
 IF OLD.status IN ('POSTED','REVERSED') AND (NEW.status <> OLD.status OR NEW.entity_id <> OLD.entity_id OR NEW.period_id <> OLD.period_id OR NEW.journal_date <> OLD.journal_date OR NEW.currency <> OLD.currency) THEN
 SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Posted journals are immutable'; END IF;
END$$
CREATE TRIGGER `financial_gl`.`trg_journal_line_guard_upd` BEFORE UPDATE ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
 IF (SELECT status FROM `financial_gl`.`journal` WHERE id=OLD.journal_id) <> 'DRAFT' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Cannot change posted journal lines'; END IF;
END$$
CREATE TRIGGER `financial_gl`.`trg_journal_line_guard_del` BEFORE DELETE ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
 IF (SELECT status FROM `financial_gl`.`journal` WHERE id=OLD.journal_id) <> 'DRAFT' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Cannot delete posted journal lines'; END IF;
END$$
CREATE TRIGGER `financial_gl`.`trg_journal_line_guard_ins` BEFORE INSERT ON `financial_gl`.`journal_line` FOR EACH ROW
BEGIN
 IF (SELECT status FROM `financial_gl`.`journal` WHERE id=NEW.journal_id) <> 'DRAFT' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Cannot add lines to posted journal'; END IF;
END$$
DELIMITER ;
