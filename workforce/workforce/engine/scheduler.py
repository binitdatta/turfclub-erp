"""24/7 scheduling (APScheduler), with exactly one scheduling process at a time.

Jobs per AI employee:
  * cron   - its working hours, e.g. the collections officer at 09:05 on weekdays (club time zone);
  * watch  - every N minutes it re-reads its worklist from the ERP (no LLM call) and starts a run only when the worklist
             changed since the last run - an event trigger built on polling, so no ERP change is needed for it.
Engine jobs:
  * escalation - pending approvals past their escalation time are flagged to TC_ADMIN; past their expiry they expire
                 and the paused run is resumed so it can record the outcome and finish;
  * sweeper    - resumes runs whose approvals were decided but not yet carried out (e.g. the web process stopped).
Leader election: the process that holds MySQL's named lock `workforce-scheduler` runs the jobs; the others stay idle
and take over within 30 seconds if the leader stops. So `WORKFORCE_SCHEDULER=embedded` in the web process and
`python -m workforce.worker` can run side by side safely.
"""
from __future__ import annotations

import logging
import threading
from datetime import datetime
from zoneinfo import ZoneInfo

from apscheduler.schedulers.background import BackgroundScheduler
from apscheduler.triggers.cron import CronTrigger
from apscheduler.triggers.interval import IntervalTrigger

from .runner import Engine, RunBusy

log = logging.getLogger(__name__)
LOCK_NAME = "workforce-scheduler"


def next_cron(expr: str, tz_name: str) -> datetime | None:
    tz = ZoneInfo(tz_name)
    try:
        return CronTrigger.from_crontab(expr, timezone=tz).get_next_fire_time(None, datetime.now(tz))
    except ValueError:
        return None


class WorkforceScheduler:
    def __init__(self, engine: Engine):
        self.engine = engine
        self.cfg = engine.cfg
        self.store = engine.store
        self.leader = False
        self._conn = None
        self._lock = threading.Lock()
        self.sched: BackgroundScheduler | None = None

    # ------------------------------------------------------------------ lifecycle
    def start(self) -> None:
        tz = ZoneInfo(self.cfg.CLUB_TIMEZONE)
        self.sched = BackgroundScheduler(timezone=tz, job_defaults={"coalesce": True, "max_instances": 1,
                                                                     "misfire_grace_time": 900})
        for e in self.engine.roster.values():
            self.sched.add_job(self.scheduled_run, CronTrigger.from_crontab(e.cron(self.cfg), timezone=tz), args=[e.code],
                               id=f"cron-{e.code}", name=f"{e.title} - schedule")
            minutes = e.watch_interval(self.cfg)
            if minutes:
                self.sched.add_job(self.watch, IntervalTrigger(minutes=minutes, timezone=tz), args=[e.code],
                                   id=f"watch-{e.code}", name=f"{e.title} - watch")
        self.sched.add_job(self.escalate, IntervalTrigger(minutes=self.cfg.ESCALATION_CHECK_MINUTES, timezone=tz),
                           id="escalation", name="Approval escalation and expiry")
        self.sched.add_job(self.sweep, IntervalTrigger(minutes=2, timezone=tz), id="sweeper", name="Resume decided runs")
        self.sched.add_job(self.elect, IntervalTrigger(seconds=30, timezone=tz), id="leader", name="Leader election")
        self.sched.start()
        self.elect()
        log.info("Workforce scheduler started (%s jobs, leader=%s)", len(self.sched.get_jobs()), self.leader)

    def shutdown(self) -> None:
        if self.sched is not None:
            self.sched.shutdown(wait=False)
        with self._lock:
            if self._conn is not None:
                try:
                    self._conn.close()
                except Exception:  # noqa: BLE001
                    pass
                self._conn = None
                self.leader = False

    def elect(self) -> None:
        """Holds the named lock on a dedicated connection; a dropped connection releases it for another process."""
        with self._lock:
            try:
                if self._conn is not None:
                    self._conn.ping(reconnect=False)
                    return
            except Exception:  # noqa: BLE001
                self._conn, self.leader = None, False
                log.warning("Lost the scheduler leader connection")
            try:
                conn = self.engine.db.raw_connection(autocommit=True)
                with conn.cursor() as cur:
                    cur.execute("SELECT GET_LOCK(%s, 0) AS ok", (LOCK_NAME,))
                    ok = bool((cur.fetchone() or {}).get("ok"))
                if ok:
                    self._conn, self.leader = conn, True
                    log.info("This process is now the workforce scheduler leader")
                else:
                    conn.close()
            except Exception:  # noqa: BLE001
                log.exception("Leader election failed")

    # ------------------------------------------------------------------ jobs
    def scheduled_run(self, code: str) -> None:
        if not self.leader or not self.store.is_enabled(code):
            return
        try:
            run_id = self.engine.start(code, "SCHEDULE", "schedule")
            log.info("Scheduled run %s of %s started", run_id, code)
        except RunBusy as e:
            log.info("Scheduled run of %s skipped: %s", code, e)

    def watch(self, code: str) -> None:
        if not self.leader or not self.store.is_enabled(code) or self.store.active_run(code):
            return
        e = self.engine.roster[code]
        try:
            facts = e.prepare(self.engine.tool_context(e, None))
        except Exception as ex:  # noqa: BLE001 - an ERP outage must not kill the scheduler
            log.warning("Watch of %s could not read the ERP: %s", code, ex)
            return
        if facts.empty:
            self.store.set_fingerprint(code, facts.fingerprint or "")
            return
        if facts.fingerprint and facts.fingerprint == self.store.fingerprint(code):
            return
        try:
            run_id = self.engine.start(code, "WATCH", "watch", facts)
            log.info("Watch of %s started run %s: %s", code, run_id, facts.headline)
        except RunBusy as ex:
            log.info("Watch run of %s skipped: %s", code, ex)

    def escalate(self) -> None:
        if not self.leader:
            return
        escalate_and_expire(self.engine)

    def sweep(self) -> None:
        if not self.leader:
            return
        for run_id in self.store.runs_needing_resume():
            log.info("Resuming run %s (a decision was recorded but not carried out)", run_id)
            self.engine.resume(run_id, "sweeper")

    def jobs(self) -> list[dict]:
        if self.sched is None:
            return []
        return [{"id": j.id, "name": j.name, "next": j.next_run_time} for j in self.sched.get_jobs()]


def escalate_and_expire(engine: Engine) -> tuple[int, int]:
    store = engine.store
    escalated = expired = 0
    for ap in store.due_for_escalation():
        if store.mark_escalated(ap["id"]):
            escalated += 1
            e = engine.roster.get(ap["employee_code"])
            store.activity("system", "Workforce engine", "ESCALATED", ap["employee_code"], ap["run_id"], ap["id"],
                           f"'{ap['title']}' was not decided by a {e.approver_label if e else ap['required_role']} in time - "
                           f"escalated to TC_ADMIN.")
            store.step(ap["run_id"], "escalation", f"Escalated to TC_ADMIN: {ap['title']}")
    for ap in store.due_for_expiry():
        if store.expire(ap["id"]):
            expired += 1
            store.activity("system", "Workforce engine", "EXPIRED", ap["employee_code"], ap["run_id"], ap["id"],
                           f"'{ap['title']}' expired - nobody decided in time; the AI will not carry it out.")
            engine.resume(ap["run_id"], "expired")
    return escalated, expired
