"""The Engine starts runs and resumes paused ones. One instance per process (web or worker).

* Each run is a LangGraph thread checkpointed in MySQL (PyMySQLSaver, schema workforce), so a run paused for approval
  survives restarts and can be resumed by whichever process records the decision.
* A MySQL named lock per run (GET_LOCK) makes sure only one process advances a run at a time - two approvers deciding
  two approvals of the same run at the same moment are applied one after the other.
* Runs execute on a small thread pool, so a web request ("Run now", "Approve") returns at once.
"""
from __future__ import annotations

import contextlib
import logging
from concurrent.futures import ThreadPoolExecutor
from datetime import date, datetime
from typing import Any, Callable, Iterator
from zoneinfo import ZoneInfo

from langgraph.checkpoint.mysql.pymysql import PyMySQLSaver
from langgraph.types import Command

from ..db import Database
from ..employees.base import Employee, ExecContext, Facts
from ..platform import Platform
from ..platform.tools import ToolContext
from .graph import RunContext, build_graph
from .store import Store, utcnow

log = logging.getLogger(__name__)


class RunBusy(RuntimeError):
    pass


def club_today(cfg) -> date:
    return datetime.now(ZoneInfo(cfg.CLUB_TIMEZONE)).date()


def default_model_factory(cfg) -> Any:
    from langchain_anthropic import ChatAnthropic

    kwargs: dict[str, Any] = dict(model=cfg.ANTHROPIC_MODEL, api_key=cfg.ANTHROPIC_API_KEY, max_tokens=cfg.ANTHROPIC_MAX_TOKENS,
                                  timeout=cfg.ANTHROPIC_TIMEOUT, max_retries=cfg.ANTHROPIC_MAX_RETRIES, stream_usage=True)
    if cfg.ANTHROPIC_BASE_URL:
        kwargs["base_url"] = cfg.ANTHROPIC_BASE_URL
    if cfg.ANTHROPIC_TEMPERATURE is not None:
        kwargs["temperature"] = cfg.ANTHROPIC_TEMPERATURE
    return ChatAnthropic(**kwargs)


class Engine:
    def __init__(self, cfg, db: Database, platform: Platform, roster: dict[str, Employee],
                 model_factory: Callable[[Any], Any] | None = None, checkpointer_factory: Callable[[], Any] | None = None):
        self.cfg = cfg
        self.db = db
        self.store = Store(db)
        self.platform = platform
        self.roster = roster
        self.model_factory = model_factory or default_model_factory
        self.checkpointer_factory = checkpointer_factory or (lambda: PyMySQLSaver.from_conn_string(cfg.mysql_url))
        self.pool = ThreadPoolExecutor(max_workers=cfg.RUN_THREADS, thread_name_prefix="wf-run")

    # ------------------------------------------------------------------ setup
    def setup(self) -> None:
        """Creates LangGraph's checkpoint tables (idempotent), registers the roster, fails runs left RUNNING by a crash."""
        with self.checkpointer_factory() as saver:
            saver.setup()
        self.store.ensure_roster(self.roster.values())
        stale = self.store.fail_stale_runs()
        if stale:
            log.warning("Marked %s run(s) left RUNNING by a stopped process as FAILED", stale)

    def shutdown(self) -> None:
        self.pool.shutdown(wait=False, cancel_futures=False)

    # ------------------------------------------------------------------ contexts
    def tool_context(self, e: Employee, run_id: int | None) -> ToolContext:
        api = self.platform.api_for(e.client_id, e.secret(self.cfg))
        return ToolContext(api=api, cfg=self.cfg, db=self.db, employee_code=e.code, today=club_today(self.cfg), run_id=run_id,
                           request_id=f"{e.client_id}-run{run_id}" if run_id else None)

    def _run_context(self, run: dict) -> RunContext:
        e = self.roster[run["employee_code"]]
        tctx = self.tool_context(e, run["id"])
        ectx = ExecContext(api=tctx.api, cfg=self.cfg, db=self.db, mailer=self.platform.mailer, employee=e, run_id=run["id"])
        trigger = {"SCHEDULE": "its schedule", "WATCH": "its watch (a change in the ERP)"}.get(
            run["trigger_type"], f"{run['triggered_by']} (run now)")
        return RunContext(run["id"], e, self.cfg, self.store, self.model_factory(self.cfg), tctx, ectx, trigger, tctx.today)

    @contextlib.contextmanager
    def _run_lock(self, run_id: int, wait_seconds: int = 120) -> Iterator[None]:
        conn = self.db.raw_connection(autocommit=True)
        try:
            with conn.cursor() as cur:
                cur.execute("SELECT GET_LOCK(%s, %s) AS ok", (f"workforce-run-{run_id}", wait_seconds))
                if not (cur.fetchone() or {}).get("ok"):
                    raise RunBusy(f"Run {run_id} is being advanced by another process.")
            yield
        finally:
            try:
                with conn.cursor() as cur:
                    cur.execute("SELECT RELEASE_LOCK(%s)", (f"workforce-run-{run_id}",))
            finally:
                conn.close()

    # ------------------------------------------------------------------ start / resume
    def start(self, code: str, trigger_type: str, triggered_by: str, facts: Facts | None = None) -> int:
        """Creates the run and executes it (in the background unless SYNC_RUNS). Raises RunBusy if one is running."""
        e = self.roster[code]
        if not self.store.is_enabled(code):
            raise RunBusy(f"{e.name} ({e.title}) is switched off.")
        active = self.store.active_run(code)
        if active:
            raise RunBusy(f"{e.name} is already working on run #{active['id']}.")
        run_id, _ = self.store.create_run(code, trigger_type, triggered_by, self.cfg.ANTHROPIC_MODEL)
        initial = {"facts": facts.to_dict()} if facts is not None else {}
        self._submit(run_id, initial)
        return run_id

    def resume(self, run_id: int, reason: str) -> None:
        self._submit(run_id, Command(resume={"reason": reason, "at": utcnow().isoformat()}))

    def _submit(self, run_id: int, payload: Any) -> None:
        if self.cfg.SYNC_RUNS:
            self._invoke(run_id, payload)
        else:
            self.pool.submit(self._invoke, run_id, payload)

    def _invoke(self, run_id: int, payload: Any) -> None:
        is_resume = isinstance(payload, Command)
        try:
            with self._run_lock(run_id):
                run = self.store.run(run_id)
                if run is None:
                    return
                if is_resume and run["status"] != "WAITING_APPROVAL":
                    log.info("Run %s is %s - nothing to resume", run_id, run["status"])
                    return
                rc = self._run_context(run)
                config = {"configurable": {"thread_id": run["thread_id"]},
                          "recursion_limit": 4 * self.cfg.MAX_TOOL_ROUNDS + 40}
                with self.checkpointer_factory() as saver:
                    graph = build_graph(rc).compile(checkpointer=saver)
                    if is_resume and not graph.get_state(config).next:
                        log.warning("Run %s has no paused step to resume", run_id)
                        return
                    graph.invoke(payload, config)
        except RunBusy as e:
            log.warning("%s", e)
        except Exception as e:  # noqa: BLE001 - recorded on the run; the scheduler and the web keep going
            log.exception("Run %s failed", run_id)
            try:
                self.store.set_run(run_id, status="FAILED", error=f"{e.__class__.__name__}: {e}"[:1000], finished_at=utcnow())
                self.store.step(run_id, "error", "The run failed", f"{e.__class__.__name__}: {e}"[:2000])
            except Exception:  # noqa: BLE001
                log.exception("Could not record the failure of run %s", run_id)
