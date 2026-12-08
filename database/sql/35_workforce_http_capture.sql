-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 10 AI Workforce: wire capture of the ERP and Keycloak calls (training)
--   workforce.http_exchange  one row per HTTP request an AI employee sent to an ERP service (/api/v1/...) or to
--                            Keycloak (its service-account token) while working on a run: method, URL, query, request
--                            headers and body, status, response headers and body, timing - and WHERE in the run it
--                            happened: the graph node (phase), the read tool Claude asked for (tool_use_id, tool_name)
--                            or the ERP write the executor carried out (action_key).
--                            Secrets are redacted before they are stored: Authorization headers, access tokens and
--                            client secrets. The bearer token's claims (who is calling, with which roles) are kept,
--                            decoded, in auth_claims.
--   Together with workforce.api_exchange (the Claude calls, database/sql/34) this is every HTTP call of a run.
--   Switch it off with WORKFORCE_CAPTURE_ERP=off in workforce/.env. Append-only. Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `workforce` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `workforce`.`http_exchange` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `run_id` bigint unsigned NOT NULL,
  `employee_code` varchar(40) NOT NULL,
  `target` varchar(20) NOT NULL,
  `phase` varchar(40) DEFAULT NULL,
  `tool_use_id` varchar(100) DEFAULT NULL,
  `tool_name` varchar(80) DEFAULT NULL,
  `action_key` varchar(120) DEFAULT NULL,
  `started_at` datetime(6) NOT NULL,
  `duration_ms` int unsigned DEFAULT NULL,
  `method` varchar(10) NOT NULL,
  `url` varchar(1000) NOT NULL,
  `request_headers` json NOT NULL,
  `request_body` longtext,
  `request_bytes` int unsigned NOT NULL DEFAULT '0',
  `auth_claims` json DEFAULT NULL,
  `status_code` smallint unsigned DEFAULT NULL,
  `response_headers` json DEFAULT NULL,
  `response_body` longtext,
  `response_bytes` int unsigned NOT NULL DEFAULT '0',
  `request_id` varchar(100) DEFAULT NULL,
  `error` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_http_exchange_run` (`run_id`, `started_at`),
  KEY `idx_http_exchange_tool` (`run_id`, `tool_use_id`),
  KEY `idx_http_exchange_employee` (`employee_code`, `created_at`),
  CONSTRAINT `fk_http_exchange_run` FOREIGN KEY (`run_id`) REFERENCES `workforce`.`run` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DROP TRIGGER IF EXISTS `workforce`.`trg_wf_http_exchange_guard_upd`;
DROP TRIGGER IF EXISTS `workforce`.`trg_wf_http_exchange_guard_del`;
DELIMITER $$
CREATE TRIGGER `workforce`.`trg_wf_http_exchange_guard_upd` BEFORE UPDATE ON `workforce`.`http_exchange` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Captured HTTP exchanges are append-only (AI audit trail)';
END$$
CREATE TRIGGER `workforce`.`trg_wf_http_exchange_guard_del` BEFORE DELETE ON `workforce`.`http_exchange` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Captured HTTP exchanges are never deleted (AI audit trail)';
END$$
DELIMITER ;
