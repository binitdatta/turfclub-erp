-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 10 AI Workforce: wire capture of the Claude Messages API (training)
--   workforce.api_exchange   one row per HTTP request the workforce sent to the Claude Messages API, exactly as it
--                            travelled: method, URL, request headers (API key redacted), the request body bytes, the
--                            status, the response headers and the response body (the server-sent event stream).
--                            Linked to its run and Claude round (llm_usage has the tokens and cost of the same round).
--                            SDK retries are separate rows (attempt 2, 3 ...). Append-only, like the rest of the trail.
--   Switch it off with WORKFORCE_CAPTURE_API=off in workforce/.env. Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `workforce` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`api_exchange` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `employee_code` varchar(40) NOT NULL,
  `round_no` smallint unsigned NOT NULL,
  `attempt` tinyint unsigned NOT NULL DEFAULT '1',
  `started_at` datetime(6) NOT NULL,
  `duration_ms` int unsigned DEFAULT NULL,
  `method` varchar(10) NOT NULL,
  `url` varchar(500) NOT NULL,
  `request_headers` json NOT NULL,
  `request_body` longtext,
  `request_bytes` int unsigned NOT NULL DEFAULT '0',
  `status_code` smallint unsigned DEFAULT NULL,
  `response_headers` json DEFAULT NULL,
  `response_body` longtext,
  `response_bytes` int unsigned NOT NULL DEFAULT '0',
  `request_id` varchar(100) DEFAULT NULL,
  `error` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_api_exchange_run` (`run_id`, `round_no`, `attempt`),
  KEY `idx_api_exchange_employee` (`employee_code`, `created_at`),
  CONSTRAINT `fk_api_exchange_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DROP TRIGGER IF EXISTS `workforce`.`trg_wf_api_exchange_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_api_exchange_guard_del`;
DELIMITER $$
CREATE TRIGGER `workforce`.`trg_wf_api_exchange_guard_upd` BEFORE UPDATE ON `workforce`.`api_exchange` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Captured API exchanges are append-only (AI audit trail)';
END$$
CREATE TRIGGER `workforce`.`trg_wf_api_exchange_guard_del` BEFORE DELETE ON `workforce`.`api_exchange` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Captured API exchanges are never deleted (AI audit trail)';
END$$
DELIMITER ;
