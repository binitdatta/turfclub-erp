-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 10 (AI Workforce: agentic AI employees with human-in-the-loop approvals)
--   New schema `workforce` (owned by the Python workforce app, port 8121):
--     ai_employee   the roster: one row per AI employee, its on/off switch and its last watch fingerprint
--     run           one row per piece of work an AI employee did (scheduled, watch-triggered or run by hand)
--     step          the timeline of a run: every node of its LangGraph graph (append-only)
--     tool_call     every read tool the model called: arguments, OK / ERROR, rows and the result it saw (append-only)
--     llm_usage     one row per Messages API call: tokens, cache write / read, cost (append-only)
--     approval      the human-in-the-loop inbox: what the AI proposes, who must approve it, the decision, escalation
--     action        every write the AI made to the ERP (or skipped), as which service account, and the ERP's answer
--     document      letters and notices the AI wrote (dunning letters), with what was sent to whom
--     activity      what people did in the workforce app: switched an employee on / off, ran it, decided an approval
--   LangGraph's own checkpoint tables (checkpoints, checkpoint_blobs, checkpoint_writes, checkpoint_migrations) are
--   created in the same schema by the app on start (PyMySQLSaver.setup()) - they hold paused runs waiting for approval.
--   Guard triggers keep the trail append-only; a decided approval can never change again.
--   Also: the two AI employees as parties in enterprise_core (they are the requester on the requisitions they raise).
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `workforce` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`ai_employee` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `updated_by` varchar(128) NOT NULL DEFAULT 'system',
  `code` varchar(40) NOT NULL,
  `name` varchar(120) NOT NULL,
  `client_id` varchar(80) NOT NULL,
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `watch_fingerprint` varchar(64) DEFAULT NULL,
  `last_run_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_ai_employee_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`run` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `employee_code` varchar(40) NOT NULL,
  `trigger_type` enum('SCHEDULE','WATCH','MANUAL') NOT NULL,
  `triggered_by` varchar(128) NOT NULL,
  `thread_id` varchar(80) NOT NULL,
  `status` enum('RUNNING','WAITING_APPROVAL','COMPLETED','NOTHING_TO_DO','FAILED') NOT NULL DEFAULT 'RUNNING',
  `model` varchar(80) NOT NULL,
  `facts_json` mediumtext,
  `proposal_json` mediumtext,
  `summary` text,
  `error` varchar(1000) DEFAULT NULL,
  `rounds` smallint unsigned NOT NULL DEFAULT '0',
  `finished_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_run_thread` (`thread_id`),
  KEY `idx_run_employee` (`employee_code`, `created_at`),
  KEY `idx_run_status` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`step` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `node` varchar(40) NOT NULL,
  `title` varchar(200) NOT NULL,
  `detail` text,
  PRIMARY KEY (`id`),
  KEY `idx_step_run` (`run_id`, `id`),
  CONSTRAINT `fk_step_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`tool_call` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `round_no` smallint unsigned NOT NULL,
  `tool_use_id` varchar(100) NOT NULL,
  `tool_name` varchar(80) NOT NULL,
  `module_code` varchar(30) NOT NULL,
  `arguments` json DEFAULT NULL,
  `status` enum('OK','DENIED','ERROR') NOT NULL,
  `result_rows` int unsigned DEFAULT NULL,
  `result_json` mediumtext,
  `error` varchar(1000) DEFAULT NULL,
  `duration_ms` int unsigned DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_tool_call_run` (`run_id`, `id`),
  KEY `idx_tool_call_tool` (`tool_name`, `created_at`),
  CONSTRAINT `fk_tool_call_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`llm_usage` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `employee_code` varchar(40) NOT NULL,
  `model` varchar(80) NOT NULL,
  `round_no` smallint unsigned NOT NULL,
  `input_tokens` int unsigned NOT NULL DEFAULT '0',
  `output_tokens` int unsigned NOT NULL DEFAULT '0',
  `cache_creation_tokens` int unsigned NOT NULL DEFAULT '0',
  `cache_read_tokens` int unsigned NOT NULL DEFAULT '0',
  `cost_usd` decimal(12,6) NOT NULL DEFAULT '0.000000',
  `stop_reason` varchar(40) DEFAULT NULL,
  `request_id` varchar(100) DEFAULT NULL,
  `latency_ms` int unsigned DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_llm_usage_created` (`created_at`),
  KEY `idx_llm_usage_employee` (`employee_code`, `created_at`),
  KEY `idx_llm_usage_run` (`run_id`),
  CONSTRAINT `fk_llm_usage_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_wf_llm_usage_1` CHECK (`cost_usd` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`approval` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `action_key` varchar(80) NOT NULL,
  `employee_code` varchar(40) NOT NULL,
  `kind` varchar(40) NOT NULL,
  `title` varchar(200) NOT NULL,
  `summary` text,
  `reasons` text,
  `payload` json NOT NULL,
  `amount` decimal(14,2) DEFAULT NULL,
  `required_role` varchar(60) NOT NULL,
  `status` enum('PENDING','APPROVED','REJECTED','EXPIRED') NOT NULL DEFAULT 'PENDING',
  `escalate_at` datetime(6) NOT NULL,
  `expires_at` datetime(6) NOT NULL,
  `escalated_at` datetime(6) DEFAULT NULL,
  `decided_by` varchar(128) DEFAULT NULL,
  `decided_name` varchar(160) DEFAULT NULL,
  `decided_at` datetime(6) DEFAULT NULL,
  `decision_comment` varchar(1000) DEFAULT NULL,
  `edited_payload` json DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_approval_action` (`run_id`, `action_key`),
  KEY `idx_approval_status` (`status`, `required_role`, `created_at`),
  KEY `idx_approval_employee` (`employee_code`, `created_at`),
  CONSTRAINT `fk_approval_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`action` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `action_key` varchar(80) NOT NULL,
  `approval_id` bigint unsigned DEFAULT NULL,
  `employee_code` varchar(40) NOT NULL,
  `client_id` varchar(80) NOT NULL,
  `kind` varchar(40) NOT NULL,
  `mode` enum('AUTO','APPROVED','REJECTED','EXPIRED','SKIPPED') NOT NULL,
  `title` varchar(200) NOT NULL,
  `status` enum('EXECUTING','DONE','FAILED','SKIPPED') NOT NULL,
  `request_json` json DEFAULT NULL,
  `response_json` mediumtext,
  `erp_reference` varchar(120) DEFAULT NULL,
  `amount` decimal(14,2) DEFAULT NULL,
  `error` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_action_key` (`run_id`, `action_key`),
  KEY `idx_action_employee` (`employee_code`, `created_at`),
  CONSTRAINT `fk_action_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_action_approval` FOREIGN KEY (`approval_id`) REFERENCES `workforce`.`approval` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`document` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `action_id` bigint unsigned DEFAULT NULL,
  `employee_code` varchar(40) NOT NULL,
  `kind` varchar(40) NOT NULL,
  `party_id` bigint unsigned DEFAULT NULL,
  `party_name` varchar(200) DEFAULT NULL,
  `recipient` varchar(254) DEFAULT NULL,
  `subject` varchar(250) NOT NULL,
  `body` mediumtext NOT NULL,
  `channel` varchar(40) NOT NULL,
  `amount` decimal(14,2) DEFAULT NULL,
  `references_json` json DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_document_party` (`employee_code`, `party_id`, `created_at`),
  KEY `idx_document_run` (`run_id`),
  CONSTRAINT `fk_document_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_document_action` FOREIGN KEY (`action_id`) REFERENCES `workforce`.`action` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`activity` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `actor` varchar(128) NOT NULL,
  `actor_name` varchar(160) DEFAULT NULL,
  `employee_code` varchar(40) DEFAULT NULL,
  `event` varchar(40) NOT NULL,
  `run_id` bigint unsigned DEFAULT NULL,
  `approval_id` bigint unsigned DEFAULT NULL,
  `detail` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_activity_created` (`created_at`),
  KEY `idx_activity_employee` (`employee_code`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DROP TRIGGER IF EXISTS `workforce`.`trg_run_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_step_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_step_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_tool_call_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_tool_call_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_llm_usage_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_llm_usage_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_approval_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_approval_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_action_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_action_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_document_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_document_guard_del`;
DROP TRIGGER IF EXISTS `workforce`.`trg_activity_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_activity_guard_del`;

DELIMITER $$
CREATE TRIGGER `workforce`.`trg_run_guard_del` BEFORE DELETE ON `workforce`.`run` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'AI employee runs are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_step_guard_upd` BEFORE UPDATE ON `workforce`.`step` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Run steps are append-only (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_step_guard_del` BEFORE DELETE ON `workforce`.`step` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Run steps are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_wf_tool_call_guard_upd` BEFORE UPDATE ON `workforce`.`tool_call` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tool calls are append-only (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_wf_tool_call_guard_del` BEFORE DELETE ON `workforce`.`tool_call` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tool calls are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_wf_llm_usage_guard_upd` BEFORE UPDATE ON `workforce`.`llm_usage` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LLM usage rows are append-only';
END$$

CREATE TRIGGER `workforce`.`trg_wf_llm_usage_guard_del` BEFORE DELETE ON `workforce`.`llm_usage` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LLM usage rows are never deleted';
END$$

-- A pending approval may be decided (once), escalated (once) or expire. Nothing else ever changes, and a decided
-- approval is frozen: who approved what, when and with which edits stays exactly as recorded.
CREATE TRIGGER `workforce`.`trg_approval_guard_upd` BEFORE UPDATE ON `workforce`.`approval` FOR EACH ROW
BEGIN
  IF OLD.status <> 'PENDING' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A decided approval cannot change (AI audit trail)';
  END IF;
  IF NEW.run_id <> OLD.run_id OR NEW.action_key <> OLD.action_key OR NEW.kind <> OLD.kind OR NEW.title <> OLD.title
     OR NOT (NEW.payload <=> OLD.payload) OR NOT (NEW.amount <=> OLD.amount) OR NEW.required_role <> OLD.required_role
     OR NEW.created_at <> OLD.created_at THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'What the AI proposed cannot be changed - edits are kept in edited_payload';
  END IF;
  IF NEW.status = 'PENDING' AND (NEW.decided_by IS NOT NULL OR NEW.decided_at IS NOT NULL) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A pending approval has no decision';
  END IF;
  IF NEW.status IN ('APPROVED', 'REJECTED') AND (NEW.decided_by IS NULL OR NEW.decided_at IS NULL) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An approval decision needs who decided and when';
  END IF;
END$$

CREATE TRIGGER `workforce`.`trg_approval_guard_del` BEFORE DELETE ON `workforce`.`approval` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Approvals are never deleted (AI audit trail)';
END$$

-- An action is written as EXECUTING before the ERP call and completed once with the ERP's answer.
CREATE TRIGGER `workforce`.`trg_action_guard_upd` BEFORE UPDATE ON `workforce`.`action` FOR EACH ROW
BEGIN
  IF OLD.status <> 'EXECUTING' THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A completed action cannot change (AI audit trail)';
  END IF;
  IF NEW.run_id <> OLD.run_id OR NEW.action_key <> OLD.action_key OR NEW.kind <> OLD.kind OR NEW.mode <> OLD.mode
     OR NEW.client_id <> OLD.client_id OR NOT (NEW.request_json <=> OLD.request_json) OR NOT (NEW.approval_id <=> OLD.approval_id) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Only the outcome of an action is filled in after the ERP call';
  END IF;
END$$

CREATE TRIGGER `workforce`.`trg_action_guard_del` BEFORE DELETE ON `workforce`.`action` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Actions are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `workforce`.`trg_document_guard_upd` BEFORE UPDATE ON `workforce`.`document` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A sent document cannot be changed';
END$$

CREATE TRIGGER `workforce`.`trg_document_guard_del` BEFORE DELETE ON `workforce`.`document` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Sent documents are never deleted';
END$$

CREATE TRIGGER `workforce`.`trg_activity_guard_upd` BEFORE UPDATE ON `workforce`.`activity` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Activity rows are append-only';
END$$

CREATE TRIGGER `workforce`.`trg_activity_guard_del` BEFORE DELETE ON `workforce`.`activity` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Activity rows are never deleted';
END$$
DELIMITER ;

-- The AI employees in the shared party register: the requester on the requisitions the replenisher raises, and the
-- sender of the collections letters. external_ref is how the workforce app finds them (no hard-coded ids).
INSERT INTO `enterprise_core`.`party` (`created_by`, `updated_by`, `party_type`, `display_name`, `external_ref`, `email`, `status`)
SELECT 'workforce-setup', 'workforce-setup', 'ORGANIZATION', 'AI Stores Replenisher (digital worker)', 'AI-REPLENISHER',
       'ai-replenisher@rstc.example', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM `enterprise_core`.`party` WHERE `external_ref` = 'AI-REPLENISHER');

INSERT INTO `enterprise_core`.`party` (`created_by`, `updated_by`, `party_type`, `display_name`, `external_ref`, `email`, `status`)
SELECT 'workforce-setup', 'workforce-setup', 'ORGANIZATION', 'AI Collections Officer (digital worker)', 'AI-COLLECTIONS',
       'ai-collections@rstc.example', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM `enterprise_core`.`party` WHERE `external_ref` = 'AI-COLLECTIONS');

SELECT 'Stage 10 (AI Workforce) applied' AS result,
       (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'workforce' AND table_type = 'BASE TABLE') AS workforce_tables,
       (SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema = 'workforce') AS workforce_guards,
       (SELECT COUNT(*) FROM `enterprise_core`.`party` WHERE `external_ref` IN ('AI-REPLENISHER', 'AI-COLLECTIONS')) AS ai_parties;
