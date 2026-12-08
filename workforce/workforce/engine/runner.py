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
from ..platform.capture import instrument
from ..platform.tools import ToolContext
from ..platform.wire import run_scope
from .graph import RunContext, build_graph
from .store import Store, utcnow


"""
=============================================================================
FUNCTIONAL AND TECHNICAL DOCUMENTATION
Module: workforce/engine/runner.py
Component: Enterprise AI Workforce - Run Lifecycle Manager
Purpose: Start, Schedule, Execute, Lock, and Resume AI Employee Runs
=============================================================================

1. MODULE PURPOSE
-----------------------------------------------------------------------------
The runner.py module provides the execution lifecycle infrastructure
used by the Enterprise AI Workforce Engine.

Its responsibility is to start and resume AI employee workflows
while coordinating:

    - AI employee registration and configuration.
    - Anthropic Claude model initialization.
    - LangGraph workflow construction.
    - MySQL-backed LangGraph checkpoint persistence.
    - Keycloak-authenticated ERP execution contexts.
    - Background execution using a thread pool.
    - MySQL named locks for concurrency control.
    - Human approval workflow resumption.
    - Run failure recording and operational logging.

The Engine class defined in this module is the primary entry point
for initiating and resuming AI employee runs.

BUSINESS EXAMPLES:

    Rex - AI Stores Replenisher

        Investigates inventory shortages and proposes
        governed purchase requisitions.

    Other registered enterprise AI employees

        Can use the same Engine infrastructure
        with their own tools, business policies,
        prompts, and execution callbacks.

IMPORTANT ARCHITECTURAL DISTINCTION:

    runner.py manages the lifecycle of AI employee runs.

    graph.py defines the LangGraph workflow.

    executor.py executes individual registered read-tool calls.

    employee.py defines employee-specific business logic.

    store.py manages the Workforce run records.

    platform components provide authenticated ERP access.

    The runner does not itself determine replenishment
    quantities or execute Procurement business rules.


2. POSITION IN THE ENTERPRISE AGENTIC AI ARCHITECTURE
-----------------------------------------------------------------------------
Conceptual end-to-end execution:

    Workforce Web UI / Scheduler / Watch Service
                        |
                        v
                  Engine.start()
                        |
                        v
                Validate AI Employee
                        |
                        v
                Create Workforce Run
                        |
                        v
                  Engine._submit()
                        |
                 +------+------+
                 |             |
                 v             v
            SYNC_RUNS      ThreadPoolExecutor
                 |             |
                 +------+------+
                        |
                        v
                  Engine._invoke()
                        |
                        v
               MySQL GET_LOCK(run_id)
                        |
                        v
                 Load Run Metadata
                        |
                        v
              Build RunContext
                        |
              +---------+---------+
              |                   |
              v                   v
        Anthropic Claude      ERP Platform
              |                   |
              v                   v
         LangGraph          Keycloak OAuth
              |                   |
              +---------+---------+
                        |
                        v
               Compile LangGraph
                        |
                        v
             PyMySQLSaver Checkpointer
                        |
                        v
                 graph.invoke()
                        |
                        v
               Business Workflow
                        |
              +---------+---------+
              |                   |
              v                   v
       Automatic Action     Human Approval
              |                   |
              v                   v
         ERP Execution      LangGraph Pause
                                  |
                                  v
                           Approval Decision
                                  |
                                  v
                            Engine.resume()
                                  |
                                  v
                         LangGraph Command
                                  |
                                  v
                          Resume Checkpoint
                                  |
                                  v
                          Continue Workflow

The MySQL named lock ensures that only one process
holding the lock can advance a particular run at a time.


3. PYTHON IMPORTS AND TECHNICAL DEPENDENCIES
-----------------------------------------------------------------------------
The module imports:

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

TECHNICAL RESPONSIBILITIES:

    contextlib:

        Provides the contextmanager decorator used
        for MySQL named-lock management.

    logging:

        Records operational warnings, execution
        failures, and diagnostic information.

    ThreadPoolExecutor:

        Executes AI employee runs using a bounded
        pool of worker threads within the process.

    date / datetime:

        Represent and calculate business dates.

    ZoneInfo:

        Applies the Turf Club's configured timezone.

    PyMySQLSaver:

        Persists LangGraph checkpoints in MySQL.

    Command:

        Represents a LangGraph control instruction,
        including resuming an interrupted graph.

    Database:

        Provides database connections and access.

    Employee:

        Defines an AI employee's registered identity,
        capabilities, and lifecycle callbacks.

    ExecContext:

        Supplies the execution context for
        employee-specific business actions.

    Facts:

        Contains prepared business facts used
        by the workflow.

    Platform:

        Provides shared enterprise services,
        including authenticated ERP clients
        and mailer integration.

    ToolContext:

        Supplies authenticated ERP access and
        configuration to investigation tools.

    RunContext:

        Combines the runtime dependencies required
        to construct an employee's LangGraph workflow.

    build_graph:

        Creates the LangGraph workflow definition.

    Store:

        Manages Workforce run records and
        related operational information.

    utcnow:

        Supplies UTC timestamps for run metadata.


4. MODULE LOGGER
-----------------------------------------------------------------------------
The module declares:

    log = logging.getLogger(__name__)

This obtains a Python logger associated with runner.py.

It is used for:

    - Reporting stale runs during startup.
    - Reporting runs that cannot be resumed.
    - Reporting MySQL lock contention.
    - Recording workflow failures.
    - Recording failures while updating run status.

The logger does not control workflow execution.

It supports operational visibility into
the Engine's behavior.


=============================================================================
COMPONENT 1: RunBusy EXCEPTION
=============================================================================

5. PURPOSE OF RunBusy
-----------------------------------------------------------------------------
The module declares:

    class RunBusy(RuntimeError):
        pass

RunBusy is a custom exception derived from RuntimeError.

It represents an operational condition where a requested
run cannot start or advance.

The current implementation uses RunBusy when:

    - An AI employee has been disabled.

    - An active run already exists for the employee.

    - A process cannot acquire the MySQL named lock
      for a particular run within the waiting period.

EXAMPLE:

    raise RunBusy(
        "Rex is already working on run #125."
    )

BUSINESS PURPOSE:

    Prevent overlapping operations that could cause
    duplicate or conflicting AI employee activity.

IMPORTANT:

    RunBusy does not represent an ERP business error.

    It identifies a Workforce execution-control condition.

    start() can propagate RunBusy to its caller.

    _invoke() catches RunBusy, logs a warning,
    and does not re-raise it.


=============================================================================
COMPONENT 2: club_today(cfg)
=============================================================================

6. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
The club_today() function returns the current calendar date
in the Turf Club's configured timezone.

FUNCTION SIGNATURE:

    def club_today(cfg) -> date:

IMPLEMENTATION:

    return datetime.now(
        ZoneInfo(cfg.CLUB_TIMEZONE)
    ).date()

STEP 1 - READ THE CONFIGURED TIMEZONE

    cfg.CLUB_TIMEZONE

    Example:

        "America/Chicago"

STEP 2 - CREATE THE TIMEZONE OBJECT

    ZoneInfo(cfg.CLUB_TIMEZONE)

STEP 3 - GET THE CURRENT LOCAL DATETIME

    datetime.now(...)

STEP 4 - EXTRACT THE CALENDAR DATE

    .date()

EXAMPLE FUNCTION CALL:

    today = club_today(cfg)

Assume:

    cfg.CLUB_TIMEZONE = "America/Chicago"

    Local date = December 1, 2026

Expected result:

    date(2026, 12, 1)

BUSINESS SIGNIFICANCE:

    AI employees should evaluate business dates
    according to the club's operating timezone.

    This is important for:

        - Inventory replenishment dates.
        - Upcoming race meeting windows.
        - Scheduled hospitality events.
        - Purchase requisition requested dates.
        - Default procurement lead-time calculations.

IMPORTANT:

    The function uses the current system time
    interpreted in the configured timezone.

    It does not receive an explicit date argument.

    It returns a date, not a datetime.

    An invalid or unavailable timezone can cause
    an exception to propagate to the caller.


=============================================================================
COMPONENT 3: default_model_factory(cfg)
=============================================================================

7. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
The default_model_factory() function constructs
the Anthropic Claude model client used by the
Workforce's LangGraph execution process.

FUNCTION SIGNATURE:

    def default_model_factory(cfg) -> Any:

The function uses:

    from langchain_anthropic import ChatAnthropic

ChatAnthropic is the LangChain integration
for Anthropic's conversational models.

The import occurs inside the function.

This means ChatAnthropic is imported when
the factory is invoked rather than as part
of the module's top-level imports.


8. ANTHROPIC MODEL CONFIGURATION
-----------------------------------------------------------------------------
The function constructs a kwargs dictionary.

CONFIGURATION:

    model=cfg.ANTHROPIC_MODEL

        Identifies the configured Anthropic model.

    api_key=cfg.ANTHROPIC_API_KEY

        Supplies credentials for model access.

    max_tokens=cfg.ANTHROPIC_MAX_TOKENS

        Configures the maximum model output tokens.

    timeout=cfg.ANTHROPIC_TIMEOUT

        Configures the model request timeout.

    max_retries=cfg.ANTHROPIC_MAX_RETRIES

        Configures retry attempts handled by
        the ChatAnthropic client.

    stream_usage=True

        Enables usage information associated
        with supported model streaming behavior.

OPTIONAL CONFIGURATION:

    cfg.ANTHROPIC_BASE_URL

        When present, supplies an alternative
        API base URL.

    cfg.ANTHROPIC_TEMPERATURE

        When not None, explicitly supplies
        the configured sampling temperature.

The function returns:

    ChatAnthropic(**kwargs)

IMPORTANT:

    This constructs a model client.

    It does not itself submit a business prompt
    or execute an Anthropic Messages request.

    Actual model invocation takes place
    inside the downstream LangGraph workflow.


9. EXAMPLE MODEL FACTORY USAGE
-----------------------------------------------------------------------------
EXAMPLE:

    model = default_model_factory(cfg)

Assume the configuration specifies:

    ANTHROPIC_MODEL:
        A configured Claude model identifier.

    ANTHROPIC_MAX_TOKENS:
        4096

    ANTHROPIC_TIMEOUT:
        120

    ANTHROPIC_MAX_RETRIES:
        2

The resulting ChatAnthropic instance
is configured with these values.

BUSINESS PURPOSE:

    Centralize model construction so different
    AI employee runs use the configured
    model provider consistently.

TECHNICAL BENEFIT:

    The factory can be replaced through
    Engine's model_factory dependency.

    This is useful for testing and for
    alternate model-client configurations.


=============================================================================
COMPONENT 4: Engine CLASS
=============================================================================

10. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
The Engine class is the shared lifecycle manager
for registered enterprise AI employees.

It is responsible for:

    - Initializing execution dependencies.
    - Preparing LangGraph checkpoint storage.
    - Registering the employee roster.
    - Creating authenticated runtime contexts.
    - Starting new employee runs.
    - Resuming paused employee runs.
    - Submitting work to a thread pool.
    - Preventing concurrent graph advancement
      for the same run.
    - Recording unexpected execution failures.

The class is designed to be instantiated
once per application process.

Examples include:

    - Workforce web application process.
    - Workforce background worker process.

IMPORTANT:

    One Engine instance per process does not mean
    one Engine instance across the entire deployment.

    Multiple processes may have their own Engine
    instances while sharing MySQL persistence.


=============================================================================
COMPONENT 5: Engine.__init__()
=============================================================================

11. CONSTRUCTOR PURPOSE
-----------------------------------------------------------------------------
The Engine constructor receives the dependencies
required to manage Workforce execution.

FUNCTION SIGNATURE:

    Engine(
        cfg,
        db,
        platform,
        roster,
        model_factory=None,
        checkpointer_factory=None
    )

PARAMETERS:

    cfg:

        Shared Workforce configuration.

    db:

        Database abstraction for Workforce records.

    platform:

        Shared Platform services including
        authenticated ERP access and mailer.

    roster:

        Dictionary of registered AI employees,
        indexed by employee code.

    model_factory:

        Optional callable used to construct
        the model client.

    checkpointer_factory:

        Optional callable used to create
        LangGraph checkpoint managers.

DEFAULT MODEL FACTORY:

    default_model_factory

DEFAULT CHECKPOINTER FACTORY:

    lambda: PyMySQLSaver.from_conn_string(
        cfg.mysql_url
    )


12. ENGINE INITIALIZATION
-----------------------------------------------------------------------------
The constructor stores its dependencies:

    self.cfg = cfg

    self.db = db

    self.platform = platform

    self.roster = roster

It also constructs:

    self.store = Store(db)

Store manages the operational persistence
of Workforce runs.

The constructor then configures:

    self.model_factory

    self.checkpointer_factory

    self.pool

The thread pool is created using:

    ThreadPoolExecutor(
        max_workers=cfg.RUN_THREADS,
        thread_name_prefix="wf-run"
    )

EXAMPLE:

    RUN_THREADS = 4

The Engine creates a thread pool capable
of executing up to four submitted tasks
concurrently in that process.

IMPORTANT:

    RUN_THREADS controls concurrency within
    one Engine process.

    It does not establish a cluster-wide
    execution limit.

    Multiple application processes can each
    have their own thread pool.

    The constructor does not start a run.

    It creates the infrastructure required
    to execute runs when requested.


=============================================================================
COMPONENT 6: Engine.setup()
=============================================================================

13. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
setup() initializes execution-related persistence
and reconciles startup state.

FUNCTION SIGNATURE:

    def setup(self) -> None:

It performs three primary operations.

STEP 1 - INITIALIZE LANGGRAPH CHECKPOINT TABLES

    with self.checkpointer_factory() as saver:
        saver.setup()

The configured checkpoint manager ensures
that the required LangGraph checkpoint
storage structures exist.

The source documentation describes this
operation as idempotent.

STEP 2 - REGISTER THE EMPLOYEE ROSTER

    self.store.ensure_roster(
        self.roster.values()
    )

This synchronizes the registered AI employee
definitions with the Workforce operational store.

STEP 3 - MARK STALE RUNS AS FAILED

    stale = self.store.fail_stale_runs()

The Store identifies runs left in RUNNING
status by an interrupted or stopped process,
according to its implementation.

If any runs are marked failed, the Engine
writes a warning to the application log.

EXAMPLE:

    engine.setup()

POSSIBLE LOG MESSAGE:

    Marked 2 run(s) left RUNNING by a
    stopped process as FAILED

IMPORTANT DISTINCTION:

    A LangGraph checkpoint may survive
    an application process restart.

    This does not mean every interrupted
    RUNNING run is automatically restarted.

    The current setup() explicitly delegates
    stale-run failure handling to Store.

    Runs paused for approval are intended
    to remain resumable through checkpoints.

    Actual status classification is determined
    by Store.fail_stale_runs().


=============================================================================
COMPONENT 7: Engine.shutdown()
=============================================================================

14. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
shutdown() initiates shutdown of the
Engine's thread pool.

IMPLEMENTATION:

    self.pool.shutdown(
        wait=False,
        cancel_futures=False
    )

PARAMETER MEANINGS:

    wait=False

        The method does not wait for all
        running tasks to finish before returning.

    cancel_futures=False

        Submitted tasks that have not started
        are not automatically cancelled.

EXAMPLE:

    engine.shutdown()

BUSINESS PURPOSE:

    Support orderly application lifecycle
    management when a web or worker
    process is stopping.

IMPORTANT:

    shutdown() does not guarantee that
    every active run has completed.

    The surrounding process lifecycle
    determines whether already-running
    threads can finish before process exit.

    The method does not independently
    update run statuses or checkpoints.


=============================================================================
COMPONENT 8: Engine.tool_context()
=============================================================================

15. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
tool_context() creates an authenticated
ToolContext for a specific AI employee.

FUNCTION SIGNATURE:

    def tool_context(
        self,
        e: Employee,
        run_id: int | None
    ) -> ToolContext:

INPUTS:

    e:

        Registered AI employee definition.

    run_id:

        Optional Workforce run identifier.

The function begins with:

    api = self.platform.api_for(
        e.client_id,
        e.secret(self.cfg)
    )

This obtains an API client associated
with the employee's configured technical identity.

For Rex:

    client_id:
        ai-replenisher

The API client is then included
in the resulting ToolContext.


16. TOOLCONTEXT CONTENTS
-----------------------------------------------------------------------------
The function constructs:

    ToolContext(
        api=api,
        cfg=self.cfg,
        db=self.db,
        employee_code=e.code,
        today=club_today(self.cfg),
        run_id=run_id,
        request_id=...
    )

FIELDS:

    api:

        Employee-specific ERP API client.

    cfg:

        Shared Workforce configuration.

    db:

        Database access abstraction.

    employee_code:

        Registered AI employee identifier.

    today:

        Current date in the club's timezone.

    run_id:

        Associated Workforce run identifier.

    request_id:

        Correlation identifier derived
        from client_id and run_id.

REQUEST ID FORMAT:

    f"{e.client_id}-run{run_id}"

EXAMPLE:

    ai-replenisher-run125

When run_id is None or otherwise falsey,
request_id is set to None.

EXAMPLE FUNCTION CALL:

    ctx = engine.tool_context(
        employee,
        125
    )

BUSINESS PURPOSE:

    Supply registered business tools with
    the correct employee identity and
    shared runtime dependencies.

IMPORTANT:

    This method creates the context.

    It does not itself invoke an ERP endpoint.

    The exact authentication mechanism
    is implemented by Platform.api_for()
    and its supporting components.


=============================================================================
COMPONENT 9: Engine._run_context()
=============================================================================

17. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
_run_context() builds the complete runtime
context required by an AI employee's LangGraph.

FUNCTION SIGNATURE:

    def _run_context(
        self,
        run: dict
    ) -> RunContext:

It receives a persisted Workforce run record.

STEP 1 - RESOLVE THE REGISTERED EMPLOYEE

    e = self.roster[run["employee_code"]]

This retrieves the Employee definition
associated with the run.

STEP 2 - CREATE TOOL CONTEXT

    tctx = self.tool_context(
        e,
        run["id"]
    )

STEP 3 - CREATE EXECUTION CONTEXT

    ectx = ExecContext(
        api=tctx.api,
        cfg=self.cfg,
        db=self.db,
        mailer=self.platform.mailer,
        employee=e,
        run_id=run["id"]
    )

STEP 4 - DETERMINE THE TRIGGER DESCRIPTION

    trigger = {
        "SCHEDULE": "its schedule",
        "WATCH": "its watch (a change in the ERP)"
    }.get(
        run["trigger_type"],
        f"{run['triggered_by']} (run now)"
    )

STEP 5 - CREATE THE MODEL CLIENT

    self.model_factory(self.cfg)

STEP 6 - BUILD RunContext

    return RunContext(...)


18. RUNCONTEXT BUSINESS SIGNIFICANCE
-----------------------------------------------------------------------------
RunContext combines the dependencies required
to construct and execute the employee workflow.

These include:

    - Run identifier.
    - Registered Employee definition.
    - Workforce configuration.
    - Operational Store.
    - Anthropic model client.
    - ToolContext.
    - ExecContext.
    - Human-readable trigger description.
    - Club business date.

The separation between ToolContext and ExecContext
supports different lifecycle responsibilities.

ToolContext:

    Used by read-oriented investigation tools.

ExecContext:

    Used by employee execution callbacks
    and business transaction processing.

EXAMPLE TRIGGER DESCRIPTIONS:

    trigger_type = "SCHEDULE"

        "its schedule"

    trigger_type = "WATCH"

        "its watch (a change in the ERP)"

    trigger_type = "MANUAL"
    triggered_by = "buyer@example.com"

        "buyer@example.com (run now)"

The final trigger description is passed
into the RunContext.

IMPORTANT:

    _run_context() does not execute the graph.

    It assembles the objects needed to
    construct and invoke the graph.


=============================================================================
COMPONENT 10: Engine._run_lock()
=============================================================================

19. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
_run_lock() implements per-run concurrency
control using MySQL named locks.

FUNCTION SIGNATURE:

    def _run_lock(
        self,
        run_id: int,
        wait_seconds: int = 120
    ) -> Iterator[None]:

The method is decorated with:

    @contextlib.contextmanager

This allows it to be used through Python's
with statement.

EXAMPLE:

    with self._run_lock(125):
        ...

BUSINESS PURPOSE:

    Prevent multiple application processes
    from advancing the same LangGraph run
    concurrently.

This is particularly important when multiple
approvers or background workers attempt to
resume the same run.


20. MYSQL NAMED LOCK ACQUISITION
-----------------------------------------------------------------------------
The method begins with:

    conn = self.db.raw_connection(
        autocommit=True
    )

It creates a database connection used
for acquiring the named lock.

The lock is requested through:

    SELECT GET_LOCK(%s, %s) AS ok

With parameters:

    (
        f"workforce-run-{run_id}",
        wait_seconds
    )

EXAMPLE:

    run_id = 125

    Lock name:

        workforce-run-125

    Wait duration:

        120 seconds

CONCEPTUAL SQL:

    SELECT GET_LOCK(
        'workforce-run-125',
        120
    ) AS ok

If the lock cannot be acquired,
the function raises:

    RunBusy(
        "Run 125 is being advanced by another process."
    )

IMPORTANT:

    The lock is associated with a specific
    MySQL connection.

    The connection remains open while
    the protected code executes.

    Another process using the same lock name
    must wait until the lock is released
    or the acquisition attempt times out.


21. WHY A PER-RUN LOCK IS IMPORTANT
-----------------------------------------------------------------------------
Consider a run paused for buyer approval.

Two authorized users submit approval decisions
at nearly the same time.

WITHOUT SERIALIZATION:

    Approver A
        |
        v
    Resume Run 125

    Approver B
        |
        v
    Resume Run 125

Both processes could attempt to advance
the same LangGraph checkpoint concurrently.

This could create conflicting state
transitions or duplicate processing.

WITH MYSQL NAMED LOCK:

    Approver A acquires:

        workforce-run-125

    Approver B requests the same lock.

    Approver B waits.

    Approver A advances the run
    and releases the lock.

    Approver B can then acquire the lock.

    Approver B re-reads the current run status.

    If the run is no longer waiting for approval,
    the second resumption is skipped.

IMPORTANT:

    The lock serializes graph advancement
    for the same run_id.

    Different run IDs use different lock names
    and may advance concurrently.

    The lock does not independently guarantee
    exactly-once execution of external ERP writes.

    External transaction idempotency requires
    additional controls in the relevant layer.


22. LOCK RELEASE AND RESOURCE CLEANUP
-----------------------------------------------------------------------------
The method includes a finally block.

It executes:

    SELECT RELEASE_LOCK(%s)

using the same run-specific lock name.

The database connection is then closed.

This cleanup is attempted even if the protected
workflow raises an exception.

IMPORTANT:

    The code attempts RELEASE_LOCK regardless
    of whether GET_LOCK successfully acquired
    the named lock.

    MySQL named locks are connection-scoped.

    Closing the connection releases locks
    still held by that connection.

    If lock release itself raises an exception,
    that exception can propagate.

The locking mechanism depends on all cooperating
processes using the same MySQL named-lock namespace.


=============================================================================
COMPONENT 11: Engine.start()
=============================================================================

23. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
start() initiates a new AI employee run.

FUNCTION SIGNATURE:

    def start(
        self,
        code: str,
        trigger_type: str,
        triggered_by: str,
        facts: Facts | None = None
    ) -> int:

PARAMETERS:

    code:

        AI employee identifier.

        Example:
            "replenisher"

    trigger_type:

        Indicates how the run was initiated.

        Examples:
            SCHEDULE
            WATCH
            MANUAL

    triggered_by:

        Identifies the initiator.

    facts:

        Optional precomputed Facts object.

RETURN TYPE:

    int

The function returns the identifier
of the newly created Workforce run.


24. STEP ONE - RESOLVE THE EMPLOYEE
-----------------------------------------------------------------------------
The method begins with:

    e = self.roster[code]

This retrieves the registered Employee
definition from the roster.

EXAMPLE:

    code = "replenisher"

    e = self.roster["replenisher"]

The resulting Employee represents Rex.

IMPORTANT:

    If code is absent from the roster,
    dictionary indexing raises KeyError.

    The method does not independently
    validate unknown employee identifiers.


25. STEP TWO - VERIFY EMPLOYEE ENABLEMENT
-----------------------------------------------------------------------------
The method checks:

    if not self.store.is_enabled(code):

If the employee is disabled, it raises RunBusy.

EXAMPLE:

    Rex has been disabled by an administrator.

    A user attempts to start Rex.

RESULT:

    RunBusy(
        "Rex (AI Stores Replenisher) is switched off."
    )

BUSINESS PURPOSE:

    Prevent disabled AI employees from
    starting new work.

IMPORTANT:

    This is an operational enablement check.

    It is not a substitute for application
    authentication or user authorization.


26. STEP THREE - CHECK FOR AN ACTIVE RUN
-----------------------------------------------------------------------------
The function executes:

    active = self.store.active_run(code)

If an active run exists, start() raises RunBusy.

EXAMPLE:

    Rex is already processing run 125.

    Another start request arrives.

RESULT:

    RunBusy(
        "Rex is already working on run #125."
    )

BUSINESS PURPOSE:

    Reduce overlapping AI employee runs
    that may duplicate investigation
    or transaction activity.

IMPORTANT CONCURRENCY LIMITATION:

    The check and subsequent create_run()
    call are separate operations.

    start() does not acquire the per-run
    MySQL named lock around these operations.

    Therefore, two concurrent start requests
    can both observe no active run unless
    the Store or database enforces additional
    atomic concurrency protection.

    The per-run lock in _invoke() does not
    by itself prevent two different run IDs
    from being created simultaneously.


27. STEP FOUR - CREATE THE WORKFORCE RUN
-----------------------------------------------------------------------------
The function calls:

    run_id, _ = self.store.create_run(
        code,
        trigger_type,
        triggered_by,
        self.cfg.ANTHROPIC_MODEL
    )

This delegates run creation to Store.

The arguments identify:

    - AI employee.
    - Trigger type.
    - Triggering user or system.
    - Configured Anthropic model.

The returned run_id identifies the
newly created Workforce run.

The underscore:

    _

is a conventional Python variable name
used when a returned value is not needed.

The second value returned by create_run()
is intentionally not used by start().


28. STEP FIVE - PREPARE INITIAL GRAPH INPUT
-----------------------------------------------------------------------------
The function constructs:

    initial = (
        {"facts": facts.to_dict()}
        if facts is not None
        else {}
    )

If a Facts object is provided:

    initial = {
        "facts": facts.to_dict()
    }

If no Facts object is provided:

    initial = {}

BUSINESS PURPOSE:

    Allow callers to start a workflow
    with precomputed business facts.

    This can be useful when facts were
    already collected by an external
    scheduling or watch process.

IMPORTANT:

    The behavior when facts are absent
    depends on the downstream graph.

    start() itself does not invoke
    employee.prepare() directly.


29. STEP SIX - SUBMIT THE RUN
-----------------------------------------------------------------------------
The method executes:

    self._submit(
        run_id,
        initial
    )

This delegates execution to _submit().

Depending on SYNC_RUNS, the run may execute:

    - Synchronously in the caller's thread.
    - Asynchronously in the process thread pool.

The function then returns:

    return run_id

IMPORTANT:

    In asynchronous mode, returning run_id
    does not mean the workflow has completed.

    It means the run record was created
    and execution was submitted.


30. EXAMPLE START CALLS
-----------------------------------------------------------------------------
EXAMPLE 1 - MANUAL EXECUTION

    run_id = engine.start(
        code="replenisher",
        trigger_type="MANUAL",
        triggered_by="buyer@example.com"
    )

EXAMPLE 2 - SCHEDULED EXECUTION

    run_id = engine.start(
        code="replenisher",
        trigger_type="SCHEDULE",
        triggered_by="scheduler"
    )

EXAMPLE 3 - WATCH-TRIGGERED EXECUTION

    run_id = engine.start(
        code="replenisher",
        trigger_type="WATCH",
        triggered_by="inventory-watch"
    )

EXAMPLE 4 - PRECOMPUTED FACTS

    run_id = engine.start(
        code="replenisher",
        trigger_type="WATCH",
        triggered_by="inventory-watch",
        facts=prepared_facts
    )

The examples assume the employee is enabled,
no active run blocks creation, and the
required dependencies are configured.


=============================================================================
COMPONENT 12: Engine.resume()
=============================================================================

31. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
resume() submits a command to continue
a previously paused LangGraph run.

FUNCTION SIGNATURE:

    def resume(
        self,
        run_id: int,
        reason: str
    ) -> None:

PARAMETERS:

    run_id:

        Identifier of the run to resume.

    reason:

        Text describing the reason
        for the resumption.

The method constructs:

    Command(
        resume={
            "reason": reason,
            "at": utcnow().isoformat()
        }
    )

and passes it to _submit().

EXAMPLE:

    engine.resume(
        run_id=125,
        reason="Buyer approved requisition"
    )

CONCEPTUAL COMMAND DATA:

    {
        "reason": "Buyer approved requisition",
        "at": "<UTC timestamp>"
    }

IMPORTANT:

    resume() does not directly verify
    the run's current approval status.

    That check occurs later in _invoke().

    The method also does not independently
    authenticate or authorize an approver.

    Approval recording and authorization
    must be handled by the calling workflow.

    The meaning of the resume payload
    is determined by the interrupted graph node.


=============================================================================
COMPONENT 13: Engine._submit()
=============================================================================

32. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
_submit() decides how a run is executed.

FUNCTION SIGNATURE:

    def _submit(
        self,
        run_id: int,
        payload: Any
    ) -> None:

It examines:

    self.cfg.SYNC_RUNS

CASE A - SYNCHRONOUS EXECUTION

    if self.cfg.SYNC_RUNS:
        self._invoke(run_id, payload)

The workflow runs in the current caller thread.

The caller does not return until _invoke()
has returned or raised an uncaught exception.

CASE B - THREAD-POOL EXECUTION

    else:
        self.pool.submit(
            self._invoke,
            run_id,
            payload
        )

The workflow is submitted to the process
thread pool.

The method does not wait for completion.

BUSINESS PURPOSE:

    Allow a web request such as Run Now
    or an approval action to submit work
    without running the entire workflow
    inside the HTTP request.

IMPORTANT:

    The thread pool provides local
    asynchronous execution.

    It is not an external durable message queue.

    A process shutdown or crash can interrupt
    running work.

    The returned Future is not retained
    by this implementation.

    Run status and logs are therefore
    important for observing execution results.


=============================================================================
COMPONENT 14: Engine._invoke()
=============================================================================

33. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
_invoke() performs the actual LangGraph
execution or resumption for one run.

FUNCTION SIGNATURE:

    def _invoke(
        self,
        run_id: int,
        payload: Any
    ) -> None:

This method coordinates:

    - New-run versus resume detection.
    - Per-run MySQL locking.
    - Run record retrieval.
    - Resume eligibility checks.
    - RunContext creation.
    - LangGraph configuration.
    - MySQL checkpoint management.
    - Graph compilation.
    - Graph invocation.
    - Failure handling.

It is the central execution method
used by both start() and resume().


34. STEP ONE - DETERMINE EXECUTION MODE
-----------------------------------------------------------------------------
The method begins with:

    is_resume = isinstance(
        payload,
        Command
    )

This checks whether the payload is
a LangGraph Command object.

If true:

    The invocation is treated as a resume.

If false:

    The invocation is treated as
    a new graph input.

EXAMPLES:

    payload = {}

        is_resume = False

    payload = Command(
        resume={"reason": "Approved"}
    )

        is_resume = True

IMPORTANT:

    The code identifies resume mode based
    on the payload's Python type.

    It does not independently check whether
    the Command contains a valid resume value.


35. STEP TWO - ACQUIRE THE RUN LOCK
-----------------------------------------------------------------------------
The method executes:

    with self._run_lock(run_id):

This acquires the MySQL named lock
associated with the run.

The protected section includes:

    - Reading current run metadata.
    - Constructing runtime dependencies.
    - Compiling the graph.
    - Checking paused state.
    - Invoking the graph.

BUSINESS PURPOSE:

    Ensure one cooperating process advances
    a particular run at a time.

The lock is released when execution leaves
the with block.

IMPORTANT:

    The lock is held across graph.invoke().

    Therefore, slow model or ERP operations
    can extend the lock-holding duration.

    Other processes requesting the same
    run lock may wait or time out.


36. STEP THREE - LOAD THE RUN RECORD
-----------------------------------------------------------------------------
The method executes:

    run = self.store.run(run_id)

This retrieves the persisted operational
record associated with the run.

If no record exists:

    if run is None:
        return

The invocation exits without
executing the graph.

BUSINESS PURPOSE:

    Avoid executing a run that has no
    corresponding Workforce run record.


37. STEP FOUR - VALIDATE RESUME ELIGIBILITY
-----------------------------------------------------------------------------
For resume requests, the function checks:

    if is_resume and run["status"] != "WAITING_APPROVAL":

If the run is not waiting for approval,
the invocation is skipped.

EXAMPLE:

    Run ID:
        125

    Current status:
        DONE

    A duplicate resume request arrives.

RESULT:

    The method logs that there is
    nothing to resume.

    The graph is not invoked.

BUSINESS PURPOSE:

    Prevent resumption requests from
    advancing runs that are no longer
    in the expected approval state.

IMPORTANT:

    This check protects resume requests.

    There is no equivalent status condition
    for a non-Command payload in this method.

    The Store and graph must provide any
    additional new-run state safeguards.


38. STEP FIVE - BUILD THE RUNTIME CONTEXT
-----------------------------------------------------------------------------
The method executes:

    rc = self._run_context(run)

This creates:

    - Employee definition.
    - ToolContext.
    - ExecContext.
    - Model client.
    - Trigger description.
    - Business date.
    - Store and configuration references.

The resulting RunContext is supplied
to build_graph().

IMPORTANT:

    The runtime context is reconstructed
    for each _invoke() call.

    On resumption, the code does not reuse
    a model client or ToolContext object
    from the original process.


39. STEP SIX - BUILD LANGGRAPH CONFIGURATION
-----------------------------------------------------------------------------
The method constructs:

    config = {
        "configurable": {
            "thread_id": run["thread_id"]
        },
        "recursion_limit":
            4 * self.cfg.MAX_TOOL_ROUNDS + 40
    }

THREAD ID:

    run["thread_id"]

    Identifies the LangGraph checkpoint thread
    associated with the Workforce run.

    The same thread ID is used to locate
    persisted workflow state during resumption.

RECURSION LIMIT:

    4 * MAX_TOOL_ROUNDS + 40

This configures the LangGraph graph-step
execution limit.

EXAMPLE:

    MAX_TOOL_ROUNDS = 10

    recursion_limit:

        4 * 10 + 40 = 80

IMPORTANT:

    LangGraph recursion_limit is a graph
    execution step limit.

    It is not a Python function recursion
    depth setting.

    It is also not an exact maximum number
    of model tool calls.

    The actual graph steps depend on the
    workflow constructed by build_graph().


40. STEP SEVEN - CREATE THE MYSQL CHECKPOINTER
-----------------------------------------------------------------------------
The method executes:

    with self.checkpointer_factory() as saver:

By default, the factory uses:

    PyMySQLSaver.from_conn_string(
        cfg.mysql_url
    )

This creates the checkpoint manager
used during graph execution.

The checkpointer is used to persist
LangGraph workflow state.

BUSINESS PURPOSE:

    Allow the workflow to preserve state
    while waiting for human approval.

    A different process can later reconstruct
    the graph and resume the same thread
    using the stored checkpoint.

IMPORTANT:

    Persistence of graph state does not
    automatically make all external
    side effects exactly-once.

    ERP transaction idempotency remains
    a separate concern.


41. STEP EIGHT - COMPILE THE LANGGRAPH
-----------------------------------------------------------------------------
The function executes:

    graph = build_graph(rc).compile(
        checkpointer=saver
    )

This performs two operations.

STEP A - BUILD GRAPH DEFINITION

    build_graph(rc)

    Constructs the workflow using
    the current RunContext.

STEP B - COMPILE WITH CHECKPOINTING

    .compile(checkpointer=saver)

    Creates an executable graph configured
    to persist its state through MySQL.

BUSINESS PURPOSE:

    Connect the AI employee's workflow
    definition to a durable checkpoint store.

IMPORTANT:

    runner.py does not define the individual
    LangGraph nodes or transitions.

    Those are implemented in graph.py.


42. STEP NINE - VERIFY THAT A RESUMABLE STEP EXISTS
-----------------------------------------------------------------------------
For resume requests, the function checks:

    if is_resume and not graph.get_state(config).next:

If the stored graph state has no next step,
the Engine logs:

    "Run <id> has no paused step to resume"

and returns.

BUSINESS PURPOSE:

    Avoid invoking a resume command when
    the checkpoint does not indicate
    any pending graph step.

IMPORTANT:

    This is an additional resume safeguard.

    The first safeguard checks the
    Workforce run status.

    The second checks the LangGraph
    checkpoint state.

    Both conditions must permit resumption
    before the graph is invoked.


43. STEP TEN - INVOKE THE LANGGRAPH
-----------------------------------------------------------------------------
The final execution statement is:

    graph.invoke(
        payload,
        config
    )

For a new run:

    payload is generally a dictionary
    containing initial graph state.

For a resumed run:

    payload is a Command object
    containing resume information.

The graph executes according to
its configured nodes and transitions.

Depending on the graph, execution may:

    - Prepare business facts.
    - Invoke Claude for investigation.
    - Execute registered read tools.
    - Validate a structured proposal.
    - Request buyer approval.
    - Execute an authorized ERP action.
    - Record completion or failure.
    - Pause for later resumption.

IMPORTANT:

    The exact nodes and transitions
    are defined by build_graph().

    runner.py provides the execution
    and checkpointing infrastructure.

    It does not itself implement
    the business workflow nodes.


=============================================================================
COMPONENT 15: ERROR HANDLING
=============================================================================

44. RUNBUSY HANDLING
-----------------------------------------------------------------------------
The _invoke() method catches:

    except RunBusy as e:

It logs the condition:

    log.warning("%s", e)

The exception is not re-raised.

BUSINESS PURPOSE:

    Prevent lock contention from propagating
    as an unhandled worker failure.

IMPORTANT OPERATIONAL CONSEQUENCE:

    If the invocation cannot acquire the lock,
    this method logs the condition and exits.

    The code does not automatically requeue
    the invocation after a lock timeout.

    A caller or surrounding workflow must
    provide any required retry behavior.


45. UNEXPECTED EXECUTION FAILURE
-----------------------------------------------------------------------------
The method catches:

    except Exception as e:

The comment explains the intended behavior:

    A failed run should not break
    the scheduler or web process.

The Engine records:

    log.exception(
        "Run %s failed",
        run_id
    )

It then attempts to update the run:

    self.store.set_run(
        run_id,
        status="FAILED",
        error=...,
        finished_at=utcnow()
    )

The error message is truncated
to 1000 characters.

The Engine also records an error step:

    self.store.step(
        run_id,
        "error",
        "The run failed",
        ...
    )

The step detail is truncated
to 2000 characters.

BUSINESS PURPOSE:

    Preserve operational visibility into
    failed AI employee runs.

IMPORTANT:

    This marks the Workforce run as FAILED.

    It does not undo external ERP operations
    that may already have completed.


46. FAILURE RECORDING FAILURE
-----------------------------------------------------------------------------
The method includes a nested exception handler.

If updating the run or inserting
the error step fails, it logs:

    "Could not record the failure of run ..."

This protects the surrounding worker
from a second uncaught exception caused
by failure-recording operations.

IMPORTANT:

    When the persistence update fails,
    the operational database may not
    contain the intended FAILED status.

    The application log may be the
    remaining diagnostic evidence.


47. END-TO-END EXAMPLE - MANUAL REX RUN
-----------------------------------------------------------------------------
SCENARIO:

    A Procurement user selects:

        Run Now

    for Rex - AI Stores Replenisher.

STEP 1 - USER REQUEST

    The Workforce web application invokes:

        engine.start(
            code="replenisher",
            trigger_type="MANUAL",
            triggered_by="buyer@example.com"
        )

STEP 2 - EMPLOYEE RESOLUTION

    The Engine retrieves Rex from
    the registered employee roster.

STEP 3 - ENABLEMENT CHECK

    The Engine confirms Rex is enabled.

STEP 4 - ACTIVE RUN CHECK

    The Engine verifies that Store does
    not report an existing active Rex run.

STEP 5 - RUN CREATION

    Store creates a new Workforce run
    and returns its run identifier.

STEP 6 - EXECUTION SUBMISSION

    With SYNC_RUNS=False, the Engine
    submits the run to ThreadPoolExecutor.

STEP 7 - PER-RUN LOCK

    The worker acquires the MySQL
    named lock for the run.

STEP 8 - RUNTIME CONTEXT

    The Engine constructs:

        - Rex Employee definition.
        - Keycloak-authenticated ToolContext.
        - ERP ExecContext.
        - Anthropic model client.
        - LangGraph RunContext.

STEP 9 - GRAPH COMPILATION

    build_graph(rc) constructs the workflow.

    PyMySQLSaver provides checkpoint persistence.

STEP 10 - GRAPH EXECUTION

    The graph begins its business workflow.

    Rex may retrieve inventory facts,
    investigate ERP information through
    Claude's tool-use requests,
    and produce a structured proposal.

STEP 11 - BUSINESS POLICY VALIDATION

    Rex's plan() determines whether the
    action is AUTO, APPROVAL, or SKIP.

STEP 12 - RESULT

    Depending on the graph and policy result,
    the run may complete, pause for approval,
    or record a failure.

The web request can return the run ID
without waiting for the background graph
execution when asynchronous mode is enabled.


48. END-TO-END EXAMPLE - HUMAN APPROVAL RESUMPTION
-----------------------------------------------------------------------------
SCENARIO:

    Rex has prepared a purchase requisition.

    The estimated total exceeds AUTO_LIMIT.

    The graph pauses for buyer approval.

INITIAL STATE:

    Workforce Run ID:
        125

    Run Status:
        WAITING_APPROVAL

    LangGraph Thread ID:
        Persisted in run["thread_id"]

    LangGraph Checkpoint:
        Stored in MySQL.

STEP 1 - BUYER DECISION

    An authorized buyer records
    the approval decision through
    the Workforce application.

STEP 2 - RESUME REQUEST

    The application invokes:

        engine.resume(
            run_id=125,
            reason="Buyer approved requisition"
        )

STEP 3 - BUILD LANGGRAPH COMMAND

    The Engine creates:

        Command(
            resume={
                "reason": "Buyer approved requisition",
                "at": utcnow().isoformat()
            }
        )

STEP 4 - SUBMIT RESUMPTION

    The command is submitted either
    synchronously or through the thread pool.

STEP 5 - ACQUIRE MYSQL LOCK

    The Engine acquires:

        workforce-run-125

STEP 6 - VALIDATE RUN STATUS

    The run must have:

        WAITING_APPROVAL

STEP 7 - REBUILD RUNTIME CONTEXT

    The Engine reconstructs Rex's
    execution dependencies.

STEP 8 - RESTORE GRAPH STATE

    PyMySQLSaver loads the checkpoint
    associated with the original thread ID.

STEP 9 - VERIFY PAUSED STEP

    graph.get_state(config).next

    must identify a pending step.

STEP 10 - RESUME GRAPH

    graph.invoke(
        Command(resume=...),
        config
    )

STEP 11 - CONTINUE BUSINESS WORKFLOW

    The graph continues according to
    its approval-handling logic.

STEP 12 - CONTROLLED EXECUTION

    If the decision and workflow permit it,
    Rex's execute() callback may create
    the Procurement requisition.

IMPORTANT:

    resume() submits a resumption signal.

    It does not itself approve the requisition.

    The authoritative approval decision must
    be recorded and enforced by the surrounding
    approval workflow.


49. EXAMPLE - TWO SIMULTANEOUS APPROVERS
-----------------------------------------------------------------------------
SCENARIO:

    Two authorized buyers submit decisions
    for the same run at nearly the same time.

    Run ID:
        125

PROCESS A:

    Calls engine.resume(125, ...)

PROCESS B:

    Calls engine.resume(125, ...)

Both submit execution tasks.

PROCESS A:

    Acquires the MySQL lock.

    Reads the current run state.

    Resumes the graph.

    Releases the lock.

PROCESS B:

    Waits for the same lock.

    Acquires the lock after Process A.

    Reads the current run state.

    If the run is no longer WAITING_APPROVAL,
    it exits without another graph invocation.

BUSINESS BENEFIT:

    Prevents two cooperating Engine processes
    from concurrently advancing the same
    LangGraph checkpoint.

IMPORTANT LIMITATION:

    If Process A leaves the run in
    WAITING_APPROVAL with another pending
    approval step, Process B may legitimately
    continue the workflow.

    Whether a submitted decision is applied
    to the correct approval record depends
    on the surrounding approval logic.

    The named lock serializes execution,
    but does not itself validate approver
    identity or decision ownership.


50. EXAMPLE - APPLICATION RESTART
-----------------------------------------------------------------------------
SCENARIO:

    Rex begins a replenishment run.

    The proposal requires buyer approval.

    LangGraph persists the workflow state
    through PyMySQLSaver.

    The run pauses.

    The web process restarts.

AFTER RESTART:

    1. A new Engine instance is created.

    2. setup() initializes checkpoint
       storage and roster information.

    3. The WAITING_APPROVAL run remains
       available if Store preserves its status.

    4. A buyer records the pending decision.

    5. engine.resume() is invoked.

    6. The Engine reconstructs RunContext.

    7. The original LangGraph thread ID
       identifies the persisted checkpoint.

    8. The graph resumes from its saved state.

BUSINESS BENEFIT:

    Human approval workflows need not depend
    on the original web process remaining alive.

IMPORTANT DISTINCTION:

    A run paused at a LangGraph interrupt
    is different from a run interrupted
    unexpectedly while actively RUNNING.

    setup() marks stale RUNNING runs as FAILED
    through the Store implementation.

    It does not automatically resume
    those failed runs.


51. FUNCTIONAL RESPONSIBILITY MATRIX
-----------------------------------------------------------------------------
Component / Method         Responsibility
-----------------------------------------------------------------------------
RunBusy                    Operational exception for
                           unavailable run execution.

club_today()               Retrieve the current business
                           date in the club timezone.

default_model_factory()    Construct the configured
                           Anthropic ChatAnthropic client.

Engine.__init__()          Initialize Engine dependencies,
                           factories, and thread pool.

Engine.setup()             Prepare checkpoints, register
                           employees, reconcile stale runs.

Engine.shutdown()          Initiate thread-pool shutdown.

Engine.tool_context()      Create employee-specific
                           authenticated ToolContext.

Engine._run_context()      Build complete LangGraph
                           runtime dependencies.

Engine._run_lock()         Serialize graph advancement
                           using MySQL named locks.

Engine.start()             Create and submit a new
                           AI employee run.

Engine.resume()            Submit a LangGraph resume
                           command for a paused run.

Engine._submit()           Select synchronous or
                           thread-pool execution.

Engine._invoke()           Compile and invoke the
                           checkpointed LangGraph.

Store                      Manage operational run
                           records and statuses.

PyMySQLSaver               Persist LangGraph checkpoints.

RunContext                 Bundle workflow dependencies.

ThreadPoolExecutor         Run tasks concurrently
                           within one process.


52. SECURITY AND GOVERNANCE CONSIDERATIONS
-----------------------------------------------------------------------------
A. EMPLOYEE-SPECIFIC TECHNICAL IDENTITY

    tool_context() requests an ERP API client
    using the registered employee's client_id
    and configured secret.

B. SEPARATION OF TOOL AND EXECUTION CONTEXTS

    ToolContext and ExecContext represent
    separate lifecycle responsibilities.

C. EMPLOYEE ENABLEMENT CONTROL

    start() checks Store.is_enabled() before
    creating a new run.

D. ACTIVE RUN CHECK

    start() checks for an existing active run.

E. PER-RUN CONCURRENCY CONTROL

    MySQL GET_LOCK serializes graph advancement
    for the same run identifier.

F. DURABLE APPROVAL CHECKPOINTS

    LangGraph state is persisted through
    the MySQL checkpoint manager.

G. RESUME STATUS VALIDATION

    _invoke() requires WAITING_APPROVAL
    before processing a resume command.

H. CHECKPOINT STATE VALIDATION

    Resume operations require a pending
    LangGraph step.

I. FAILURE RECORDING

    Unexpected workflow failures are logged
    and recorded through Store.

J. CONTROLLED EXECUTION THREADS

    RUN_THREADS limits concurrent execution
    tasks within a process.

IMPORTANT SECURITY BOUNDARIES:

    runner.py does not itself validate
    a user's Keycloak access token.

    It does not determine whether a caller
    possesses PROCUREMENT_MANAGE.

    It does not independently authorize
    an approval decision.

    These responsibilities belong to
    the web security and approval layers.

    The runner coordinates execution after
    those boundaries have been applied.


53. TECHNICAL LIMITATIONS AND OPERATIONAL CONSIDERATIONS
-----------------------------------------------------------------------------
A. IN-PROCESS EXECUTION

    ThreadPoolExecutor is not a durable
    external work queue.

B. PER-PROCESS CONCURRENCY

    RUN_THREADS limits threads per Engine
    instance, not across all processes.

C. PER-RUN LOCKING

    The MySQL named lock applies to one run ID.

    It does not create an employee-wide lock.

D. ACTIVE RUN RACE CONDITION

    The separate active_run() and create_run()
    operations may require additional
    database-level atomic protection.

E. LOCK TIMEOUT

    _run_lock() waits up to 120 seconds
    by default for the named lock.

F. NO AUTOMATIC LOCK-CONTENTION RETRY

    A RunBusy condition inside _invoke()
    is logged without requeuing the task.

G. NO AUTOMATIC RECOVERY OF STALE RUNNING WORK

    setup() marks stale RUNNING runs FAILED
    rather than automatically replaying them.

H. CHECKPOINTING IS NOT ERP IDEMPOTENCY

    MySQL checkpoint persistence cannot
    independently prevent duplicate
    external business transactions.

I. CHECKPOINTER DEPENDENCY

    Durable resume behavior depends on
    working MySQL checkpoint storage.

J. STATE AND STORE CONSISTENCY

    Run metadata in Store and graph checkpoints
    are distinct persistence concerns.

    Their consistency depends on the
    surrounding workflow implementation.

K. MODEL CLIENT CREATION

    A model client is constructed when
    _run_context() is called.

L. NO DIRECT BUSINESS POLICY VALIDATION

    runner.py does not apply quantity,
    price, or monetary approval limits.

M. NO GRAPH NODE IMPLEMENTATION

    The workflow itself is defined in graph.py.

N. NO BUILT-IN APPROVER AUTHORIZATION

    resume() accepts a run ID and reason
    without directly verifying user roles.

O. SYNCHRONOUS MODE

    SYNC_RUNS=True executes the workflow
    in the calling thread.

P. ASYNCHRONOUS MODE

    SYNC_RUNS=False submits the workflow
    to the local thread pool.

Q. NO FUTURE TRACKING IN _submit()

    The Future returned by pool.submit()
    is not retained.

R. NO DIRECT SCHEDULER IMPLEMENTATION

    The runner accepts scheduling triggers,
    but does not itself implement cron
    scheduling or inventory watch polling.


54. FUNCTIONAL SUMMARY
-----------------------------------------------------------------------------
runner.py manages the execution lifecycle
of Enterprise AI Workforce runs.

Its main responsibilities are:

    1. Initialize Workforce Engine dependencies.

    2. Prepare MySQL LangGraph checkpoint storage.

    3. Register AI employees in the operational Store.

    4. Build employee-specific authenticated contexts.

    5. Construct configured Anthropic model clients.

    6. Start new employee runs.

    7. Submit work to a bounded thread pool.

    8. Prevent concurrent advancement of the same run.

    9. Build and compile LangGraph workflows.

   10. Persist and restore graph execution state.

   11. Resume workflows paused for human approval.

   12. Record failures without terminating the
       scheduler or web application process.

BUSINESS BENEFIT:

    Enables enterprise AI employees to operate
    through repeatable, governed workflows
    without requiring users to wait for
    long-running AI processing.

    Human approvals can survive process
    restarts because workflow checkpoints
    are stored in MySQL.

TECHNICAL BENEFIT:

    Separates execution orchestration from
    employee-specific business logic,
    model investigation, tool execution,
    and ERP transaction processing.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    Enterprise AI workflows must not depend
    solely on an LLM conversation or an
    individual application process.

    Production-oriented AI systems need:

        - Durable workflow checkpoints.
        - Explicit employee identities.
        - Controlled runtime contexts.
        - Concurrency safeguards.
        - Human approval boundaries.
        - Recoverable operational state.
        - Centralized failure handling.
        - Separation of AI reasoning from
          authoritative business execution.

    The AI employee defines its capabilities.

    The LangGraph workflow defines execution steps.

    The runner manages execution and resumption.

    MySQL stores operational and checkpoint state.

    Keycloak and ERP services enforce
    enterprise access boundaries.

=============================================================================
"""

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
        self.capture_ready = bool(self.cfg.CAPTURE_API) and self._has_table("api_exchange")
        if self.cfg.CAPTURE_API and not self.capture_ready:
            log.warning("WORKFORCE_CAPTURE_API is on but workforce.api_exchange is missing - apply "
                        "database/sql/34_workforce_api_capture.sql; Claude API calls are not captured until then")
        self.wire_ready = bool(getattr(self.cfg, "CAPTURE_ERP", True)) and self._has_table("http_exchange")
        if getattr(self.cfg, "CAPTURE_ERP", True) and not self.wire_ready:
            log.warning("WORKFORCE_CAPTURE_ERP is on but workforce.http_exchange is missing - apply "
                        "database/sql/35_workforce_http_capture.sql; ERP and Keycloak calls are not captured until then")
        stale = self.store.fail_stale_runs()
        if stale:
            log.warning("Marked %s run(s) left RUNNING by a stopped process as FAILED", stale)

    def wire(self, run_id: int, code: str):
        """Records every ERP and Keycloak HTTP call made inside the block on the run (platform/wire.py)."""
        if not getattr(self, "wire_ready", False):
            return contextlib.nullcontext()
        return run_scope(lambda call: self.store.http_exchange(run_id, code, call, self.cfg.CAPTURE_MAX_BYTES))

    def _has_table(self, name: str) -> bool:
        return bool(self.db.scalar("SELECT COUNT(*) AS n FROM information_schema.tables WHERE table_schema = DATABASE() "
                                   "AND table_name = %s", (name,)))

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
        model = self.model_factory(self.cfg)
        if getattr(self, "capture_ready", False):
            model = instrument(model, self.cfg)
        return RunContext(run["id"], e, self.cfg, self.store, model, tctx, ectx, trigger, tctx.today,
                          capture=getattr(self, "capture_ready", False))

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
                with self.checkpointer_factory() as saver, self.wire(run_id, rc.employee.code):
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
