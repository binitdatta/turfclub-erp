-- =============================================================================
-- Rollingstone Turf Club ERP - Stage 9 (LangGraph chatbot on the Anthropic Messages API)
--   New schema `chatbot` (owned by the Python chatbot, port 8120) - the AI audit trail:
--     conversation   one thread per signed-in user (archived, never deleted)
--     message        every user question and assistant answer, with stop reason, error and latency
--     tool_call      every tool the model asked for: arguments, DENIED (the user lacks the module role) / OK / ERROR,
--                    rows returned and the (truncated) result - the data the answer was built from
--     llm_usage      one row per Messages API call: input / output / cache write / cache read tokens, cost, request id
--   Guard triggers keep the trail append-only: no deletes; usage rows and tool results never change.
-- Re-runnable.
-- =============================================================================
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `chatbot` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chatbot`.`conversation` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `updated_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  `user_name` varchar(128) NOT NULL,
  `display_name` varchar(160) DEFAULT NULL,
  `title` varchar(200) NOT NULL,
  `model` varchar(80) NOT NULL,
  `archived` tinyint(1) NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  KEY `idx_conversation_user` (`user_name`, `archived`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chatbot`.`message` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `conversation_id` bigint unsigned NOT NULL,
  `role` enum('USER','ASSISTANT') NOT NULL,
  `content` mediumtext NOT NULL,
  `stop_reason` varchar(40) DEFAULT NULL,
  `error` varchar(500) DEFAULT NULL,
  `latency_ms` int unsigned DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_message_conversation` (`conversation_id`, `id`),
  CONSTRAINT `fk_message_conversation` FOREIGN KEY (`conversation_id`) REFERENCES `chatbot`.`conversation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chatbot`.`tool_call` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `conversation_id` bigint unsigned NOT NULL,
  `message_id` bigint unsigned DEFAULT NULL,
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
  KEY `idx_tool_call_conversation` (`conversation_id`, `id`),
  KEY `idx_tool_call_message` (`message_id`),
  KEY `idx_tool_call_tool` (`tool_name`, `created_at`),
  CONSTRAINT `fk_tool_call_conversation` FOREIGN KEY (`conversation_id`) REFERENCES `chatbot`.`conversation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_tool_call_message` FOREIGN KEY (`message_id`) REFERENCES `chatbot`.`message` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `chatbot`.`llm_usage` (
  `id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  `conversation_id` bigint unsigned NOT NULL,
  `message_id` bigint unsigned DEFAULT NULL,
  `user_name` varchar(128) NOT NULL,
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
  KEY `idx_llm_usage_user` (`user_name`, `created_at`),
  KEY `idx_llm_usage_conversation` (`conversation_id`),
  CONSTRAINT `fk_llm_usage_conversation` FOREIGN KEY (`conversation_id`) REFERENCES `chatbot`.`conversation` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `fk_llm_usage_message` FOREIGN KEY (`message_id`) REFERENCES `chatbot`.`message` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `chk_llm_usage_1` CHECK (`cost_usd` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DROP TRIGGER IF EXISTS `chatbot`.`trg_conversation_guard_del`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_message_guard_upd`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_message_guard_del`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_tool_call_guard_upd`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_tool_call_guard_del`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_llm_usage_guard_upd`;
DROP TRIGGER IF EXISTS `chatbot`.`trg_llm_usage_guard_del`;

DELIMITER $$
CREATE TRIGGER `chatbot`.`trg_conversation_guard_del` BEFORE DELETE ON `chatbot`.`conversation` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Conversations are archived, never deleted (AI audit trail)';
END$$

CREATE TRIGGER `chatbot`.`trg_message_guard_upd` BEFORE UPDATE ON `chatbot`.`message` FOR EACH ROW
BEGIN
  IF NEW.conversation_id <> OLD.conversation_id OR NEW.role <> OLD.role OR NEW.content <> OLD.content THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Chat messages cannot be changed (AI audit trail)';
  END IF;
END$$

CREATE TRIGGER `chatbot`.`trg_message_guard_del` BEFORE DELETE ON `chatbot`.`message` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Chat messages are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `chatbot`.`trg_tool_call_guard_upd` BEFORE UPDATE ON `chatbot`.`tool_call` FOR EACH ROW
BEGIN
  IF NOT (OLD.message_id IS NULL AND NEW.message_id IS NOT NULL)
     OR NEW.tool_name <> OLD.tool_name OR NEW.status <> OLD.status OR NOT (NEW.result_json <=> OLD.result_json)
     OR NOT (NEW.arguments <=> OLD.arguments) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tool calls are append-only - only the answer they belong to is filled in later';
  END IF;
END$$

CREATE TRIGGER `chatbot`.`trg_tool_call_guard_del` BEFORE DELETE ON `chatbot`.`tool_call` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Tool calls are never deleted (AI audit trail)';
END$$

CREATE TRIGGER `chatbot`.`trg_llm_usage_guard_upd` BEFORE UPDATE ON `chatbot`.`llm_usage` FOR EACH ROW
BEGIN
  IF NOT (OLD.message_id IS NULL AND NEW.message_id IS NOT NULL)
     OR NEW.input_tokens <> OLD.input_tokens OR NEW.output_tokens <> OLD.output_tokens
     OR NEW.cache_creation_tokens <> OLD.cache_creation_tokens OR NEW.cache_read_tokens <> OLD.cache_read_tokens
     OR NEW.cost_usd <> OLD.cost_usd OR NEW.model <> OLD.model THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LLM usage rows are append-only';
  END IF;
END$$

CREATE TRIGGER `chatbot`.`trg_llm_usage_guard_del` BEFORE DELETE ON `chatbot`.`llm_usage` FOR EACH ROW
BEGIN
  SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'LLM usage rows are never deleted';
END$$
DELIMITER ;

SELECT 'Stage 9 applied' AS result,
       (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'chatbot' AND table_type = 'BASE TABLE') AS chatbot_tables,
       (SELECT COUNT(*) FROM information_schema.triggers WHERE trigger_schema = 'chatbot') AS chatbot_guards;
