"""Everything the engine records in the workforce schema. All times are UTC (the connection runs with time_zone +00:00);
the web layer shows them in the club's time zone."""
from __future__ import annotations

import uuid
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from typing import Any

import pymysql

from ..db import Database, to_json
from .usage import Usage

RUN_COLUMNS = {"status", "facts_json", "proposal_json", "summary", "error", "rounds", "finished_at"}


def utcnow() -> datetime:
    return datetime.now(timezone.utc).replace(tzinfo=None, microsecond=0)


class Store:
    def __init__(self, db: Database):
        self.db = db

    # ------------------------------------------------------------------ roster
    def ensure_roster(self, employees) -> None:
        for e in employees:
            self.db.execute("INSERT INTO ai_employee (code, name, client_id) VALUES (%s, %s, %s) "
                            "ON DUPLICATE KEY UPDATE name = VALUES(name), client_id = VALUES(client_id)",
                            (e.code, f"{e.name} - {e.title}", e.client_id))

    def roster_rows(self) -> dict[str, dict]:
        return {r["code"]: r for r in self.db.query("SELECT * FROM ai_employee")}

    def is_enabled(self, code: str) -> bool:
        return bool(self.db.scalar("SELECT enabled FROM ai_employee WHERE code = %s", (code,)))

    def set_enabled(self, code: str, enabled: bool, actor: str) -> None:
        self.db.update("UPDATE ai_employee SET enabled = %s, updated_by = %s WHERE code = %s", (1 if enabled else 0, actor, code))

    def fingerprint(self, code: str) -> str | None:
        return self.db.scalar("SELECT watch_fingerprint FROM ai_employee WHERE code = %s", (code,))

    def set_fingerprint(self, code: str, value: str | None) -> None:
        self.db.update("UPDATE ai_employee SET watch_fingerprint = %s WHERE code = %s", (value, code))

    # ------------------------------------------------------------------ runs
    def create_run(self, code: str, trigger_type: str, triggered_by: str, model: str) -> tuple[int, str]:
        thread_id = f"wf-{code}-{uuid.uuid4().hex[:20]}"
        run_id = self.db.execute("INSERT INTO run (employee_code, trigger_type, triggered_by, thread_id, model) "
                                 "VALUES (%s, %s, %s, %s, %s)", (code, trigger_type, triggered_by[:128], thread_id, model))
        self.db.update("UPDATE ai_employee SET last_run_at = %s WHERE code = %s", (utcnow(), code))
        return run_id, thread_id

    def run(self, run_id: int) -> dict | None:
        return self.db.one("SELECT * FROM run WHERE id = %s", (run_id,))

    def set_run(self, run_id: int, **fields) -> None:
        bad = set(fields) - RUN_COLUMNS
        if bad:
            raise ValueError(f"Unknown run columns {bad}")
        if not fields:
            return
        cols = ", ".join(f"`{k}` = %s" for k in fields)
        self.db.update(f"UPDATE run SET {cols} WHERE id = %s", (*fields.values(), run_id))

    def active_run(self, code: str) -> dict | None:
        return self.db.one("SELECT id, status FROM run WHERE employee_code = %s AND status = 'RUNNING' ORDER BY id DESC LIMIT 1",
                           (code,))

    def fail_stale_runs(self, older_than_minutes: int = 120) -> int:
        return self.db.update("UPDATE run SET status = 'FAILED', error = 'The process running it stopped before it finished.', "
                              "finished_at = %s WHERE status = 'RUNNING' AND updated_at < %s",
                              (utcnow(), utcnow() - timedelta(minutes=older_than_minutes)))

    def step(self, run_id: int, node: str, title: str, detail: str | None = None) -> None:
        self.db.execute("INSERT INTO step (run_id, node, title, detail) VALUES (%s, %s, %s, %s)",
                        (run_id, node, title[:200], detail))

    def tool_call(self, run_id: int, round_no: int, o) -> int:
        return self.db.execute(
            "INSERT INTO tool_call (run_id, round_no, tool_use_id, tool_name, module_code, arguments, status, result_rows, "
            "result_json, error, duration_ms) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)",
            (run_id, round_no, o.tool_use_id[:100], o.name[:80], o.module[:30], to_json(o.arguments), o.status, o.rows,
             o.stored_json, (o.error or None) and o.error[:1000], o.duration_ms))

    def usage(self, run_id: int, code: str, model: str, round_no: int, usage: Usage, cost: Decimal, stop_reason: str | None,
              request_id: str | None, latency_ms: int) -> None:
        self.db.execute(
            "INSERT INTO llm_usage (run_id, employee_code, model, round_no, input_tokens, output_tokens, cache_creation_tokens, "
            "cache_read_tokens, cost_usd, stop_reason, request_id, latency_ms) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (run_id, code, model[:80], round_no, usage.input_tokens, usage.output_tokens, usage.cache_creation_tokens,
             usage.cache_read_tokens, cost, stop_reason, (request_id or None) and request_id[:100], latency_ms))

    # ------------------------------------------------------------------ approvals
    def create_approval(self, run_id: int, code: str, action, required_role: str, escalate_minutes: int,
                        expire_hours: int) -> int:
        """Idempotent per (run, action key): re-running the node after a crash never creates a second approval."""
        now = utcnow()
        self.db.execute(
            "INSERT IGNORE INTO approval (run_id, action_key, employee_code, kind, title, summary, reasons, payload, amount, "
            "required_role, escalate_at, expires_at) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (run_id, action.key, code, action.kind, action.title[:200], action.summary, "\n".join(action.reasons),
             to_json(action.payload), action.amount, required_role, now + timedelta(minutes=escalate_minutes),
             now + timedelta(hours=expire_hours)))
        return self.db.scalar("SELECT id FROM approval WHERE run_id = %s AND action_key = %s", (run_id, action.key))

    def approval(self, approval_id: int) -> dict | None:
        return self.db.one("SELECT * FROM approval WHERE id = %s", (approval_id,))

    def approvals_of_run(self, run_id: int) -> list[dict]:
        return self.db.query("SELECT * FROM approval WHERE run_id = %s ORDER BY id", (run_id,))

    def pending_of_run(self, run_id: int) -> int:
        return int(self.db.scalar("SELECT COUNT(*) AS n FROM approval WHERE run_id = %s AND status = 'PENDING'", (run_id,)) or 0)

    def decide(self, approval_id: int, status: str, username: str, name: str, comment: str | None,
               edited_payload: dict | None) -> bool:
        """APPROVED / REJECTED. Only a PENDING approval can be decided - the first decision wins."""
        return self.db.update(
            "UPDATE approval SET status = %s, decided_by = %s, decided_name = %s, decided_at = %s, decision_comment = %s, "
            "edited_payload = %s WHERE id = %s AND status = 'PENDING'",
            (status, username[:128], (name or username)[:160], utcnow(), (comment or None) and comment[:1000],
             to_json(edited_payload) if edited_payload is not None else None, approval_id)) == 1

    def due_for_escalation(self) -> list[dict]:
        return self.db.query("SELECT * FROM approval WHERE status = 'PENDING' AND escalated_at IS NULL AND escalate_at <= %s",
                             (utcnow(),))

    def mark_escalated(self, approval_id: int) -> bool:
        return self.db.update("UPDATE approval SET escalated_at = %s WHERE id = %s AND status = 'PENDING' AND escalated_at IS NULL",
                              (utcnow(), approval_id)) == 1

    def due_for_expiry(self) -> list[dict]:
        return self.db.query("SELECT * FROM approval WHERE status = 'PENDING' AND expires_at <= %s", (utcnow(),))

    def expire(self, approval_id: int) -> bool:
        return self.db.update("UPDATE approval SET status = 'EXPIRED', decided_at = %s, decided_by = 'system', "
                              "decided_name = 'Expired - nobody decided in time' WHERE id = %s AND status = 'PENDING'",
                              (utcnow(), approval_id)) == 1

    def runs_needing_resume(self) -> list[int]:
        """Runs paused for approval where a decision exists that has not been carried out (e.g. the web process stopped
        between recording the decision and resuming the run)."""
        rows = self.db.query(
            "SELECT DISTINCT r.id FROM run r JOIN approval a ON a.run_id = r.id LEFT JOIN action x ON x.run_id = a.run_id "
            "AND x.action_key = a.action_key WHERE r.status = 'WAITING_APPROVAL' AND a.status <> 'PENDING' AND x.id IS NULL")
        return [r["id"] for r in rows]

    # ------------------------------------------------------------------ actions & documents
    def action(self, run_id: int, key: str) -> dict | None:
        return self.db.one("SELECT * FROM action WHERE run_id = %s AND action_key = %s", (run_id, key))

    def begin_action(self, run_id: int, key: str, approval_id: int | None, code: str, client_id: str, kind: str, mode: str,
                     title: str, request: Any, amount: float | None, status: str = "EXECUTING") -> int | None:
        """Writes the action BEFORE the ERP call. Returns None if this action was already started (never run it twice)."""
        try:
            return self.db.execute(
                "INSERT INTO action (run_id, action_key, approval_id, employee_code, client_id, kind, mode, title, status, "
                "request_json, amount) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
                (run_id, key, approval_id, code, client_id, kind, mode, title[:200], status, to_json(request), amount))
        except pymysql.err.IntegrityError:
            return None

    def finish_action(self, action_id: int, status: str, erp_reference: str | None, response: Any, error: str | None) -> None:
        self.db.update("UPDATE action SET status = %s, erp_reference = %s, response_json = %s, error = %s WHERE id = %s",
                       (status, (erp_reference or None) and erp_reference[:120],
                        to_json(response) if response is not None else None, (error or None) and error[:1000], action_id))

    def document(self, run_id: int, action_id: int, code: str, d: dict) -> int:
        return self.db.execute(
            "INSERT INTO document (run_id, action_id, employee_code, kind, party_id, party_name, recipient, subject, body, "
            "channel, amount, references_json) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (run_id, action_id, code, d.get("kind") or "LETTER", d.get("party_id"), (d.get("party_name") or "")[:200] or None,
             (d.get("recipient") or None) and d["recipient"][:254], (d.get("subject") or "")[:250], d.get("body") or "",
             (d.get("channel") or "")[:40], d.get("amount"), to_json(d.get("references")) if d.get("references") else None))

    # ------------------------------------------------------------------ people's activity
    def activity(self, actor: str, actor_name: str | None, event: str, code: str | None = None, run_id: int | None = None,
                 approval_id: int | None = None, detail: str | None = None) -> None:
        self.db.execute("INSERT INTO activity (actor, actor_name, employee_code, event, run_id, approval_id, detail) "
                        "VALUES (%s,%s,%s,%s,%s,%s,%s)",
                        (actor[:128], (actor_name or None) and actor_name[:160], code, event[:40], run_id, approval_id,
                         (detail or None) and detail[:1000]))
