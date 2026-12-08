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


"""
=============================================================================
FUNCTIONAL AND ARCHITECTURAL DOCUMENTATION
Module: workforce/engine/store.py
Component: Enterprise AI Workforce - Operational Persistence Layer
Purpose: Record AI Employee Activity, Workflow Runs, Approvals,
         Tool Calls, LLM Costs, Business Actions, and Audit History
=============================================================================

1. THE BIG PICTURE - WHY DOES AN AI WORKFORCE NEED A STORE?
-----------------------------------------------------------------------------
Imagine a company employing several human workers.

The company needs records showing:

    - Who its employees are.
    - Whether an employee is authorized to work.
    - Which work assignments were started.
    - What activities were performed.
    - Which information was investigated.
    - What decisions were proposed.
    - Who approved or rejected requests.
    - Which business transactions were completed.
    - Which assignments failed.
    - What operational expenses were incurred.

An Enterprise AI Workforce needs similar records.

For example, Rex may investigate an inventory shortage,
consult ERP purchase history, propose a replenishment
requisition, and request approval from a Procurement buyer.

Several questions must be answerable afterward:

    When did Rex start working?

    Why was the run initiated?

    Which Anthropic model did Rex use?

    Which ERP tools were called?

    How many tokens were consumed?

    What did Rex propose?

    Did company policy require human approval?

    Who approved the proposed action?

    Did the Procurement API create the requisition?

    What ERP reference was returned?

    Did any operation fail?

store.py provides the database operations used to
record and retrieve these important facts.

IMPORTANT:

    Store is not the AI reasoning engine.

    It does not invoke Anthropic Claude.

    It does not construct LangGraph workflows.

    It does not execute ERP purchase requisitions.

    It provides persistent operational records
    used by the Workforce Engine and other components.


=============================================================================
2. REAL-LIFE ANALOGY - THE COMPANY'S OPERATING LEDGER
=============================================================================

Consider a traditional business that maintains
several administrative registers.

EMPLOYEE REGISTER:

    Lists employees and their working status.

WORK ASSIGNMENT REGISTER:

    Records work assigned to each employee.

ACTIVITY JOURNAL:

    Records significant processing steps.

APPROVAL REGISTER:

    Records requests requiring management decisions.

TRANSACTION REGISTER:

    Records authorized business actions.

COST REGISTER:

    Records operating expenses.

AUDIT REGISTER:

    Records relevant user and system activities.

The Workforce Store implements similar capabilities
using relational database tables.

However, these records are not a general ledger
in the financial accounting sense.

They are operational records supporting AI
execution, traceability, and governance.


=============================================================================
3. WHERE STORE FITS IN THE ARCHITECTURE
=============================================================================

    Workforce Web UI / Scheduler
                 |
                 v
             runner.py
                 |
                 v
          LangGraph Workflow
                 |
       +---------+----------+
       |                    |
       v                    v
    Claude Agent       Human Approval
       |                    |
       v                    v
    Tool Execution      Buyer Decision
       |                    |
       +---------+----------+
                 |
                 v
            Store Methods
                 |
                 v
           Database Abstraction
                 |
                 v
         MySQL Workforce Schema
                 |
       +---------+----------+
       |                    |
       v                    v
    Operational Tables   Workflow Records
                 |
                 v
       Monitoring / Audit / Reporting

The Store class provides a common persistence interface
for operational components.

Instead of allowing each component to construct arbitrary
SQL statements for every operation, the Store centralizes
many recurring database interactions.


=============================================================================
4. OPERATIONAL STORAGE VS. LANGGRAPH CHECKPOINTING
=============================================================================

The architecture maintains two different kinds
of persistent information.

A. OPERATIONAL BUSINESS RECORDS

    Managed through Store.

    Examples:

        AI employee registration.
        Run status.
        Human approvals.
        Tool call results.
        Model usage and costs.
        ERP action outcomes.
        Activity history.

B. LANGGRAPH EXECUTION CHECKPOINTS

    Managed through PyMySQLSaver in runner.py.

    Examples:

        Current graph execution state.
        Conversation messages.
        Pending graph transitions.
        State required to resume an interrupt.

REAL-LIFE ANALOGY:

    Store is the organization's official
    work register and activity journal.

    LangGraph checkpoints are the working
    file that allows an employee to resume
    an unfinished assignment.

Both are important.

A completed audit record does not by itself
restore LangGraph state.

Similarly, a graph checkpoint does not replace
the need for business transaction history.


=============================================================================
5. DATABASE TABLES USED BY STORE
=============================================================================

The Store implementation accesses these tables
in the Workforce database schema.

TABLE: ai_employee

    Registered AI employees.
    Enablement status.
    Last run information.
    Worklist fingerprints.

TABLE: run

    Individual AI employee executions.
    Trigger information.
    LangGraph thread identifier.
    Model identifier.
    Run status and outcome.

TABLE: step

    Significant execution milestones
    recorded during a run.

TABLE: tool_call

    Registered tool invocations.
    Input arguments.
    Execution status.
    Result and duration.

TABLE: llm_usage

    Anthropic model usage.
    Token counts.
    Estimated model costs.
    Request and latency information.

TABLE: approval

    Human approval requests.
    Required roles.
    Decisions and comments.
    Approval deadlines.
    Buyer-edited payloads.

TABLE: action

    Recorded business execution attempts.
    Request payloads.
    Execution outcomes.
    ERP references.

TABLE: document

    Documents associated with
    completed Workforce actions.

TABLE: activity

    Significant human and system activities.

IMPORTANT:

    These are the tables referenced by the Python code.

    Their actual column definitions, constraints,
    indexes, and foreign keys are determined
    by the database schema.


=============================================================================
6. UTC TIME HANDLING
=============================================================================

The module includes:

    def utcnow() -> datetime:
        return datetime.now(timezone.utc).replace(
            tzinfo=None,
            microsecond=0
        )

PURPOSE:

    Generate the current UTC time
    for operational database records.

PROCESSING:

    1. Obtain the current UTC datetime.

    2. Remove timezone information
       from the Python datetime object.

    3. Remove microsecond precision.

RETURN VALUE:

    A timezone-naive datetime
    representing a UTC time.

EXAMPLE:

    utcnow()

    Illustrative result:

        datetime(2026, 12, 1, 15, 30, 0)

IMPORTANT:

    Although the returned Python datetime
    has no tzinfo, the value is intended
    to represent UTC.

    The module assumes the database connection
    operates with time_zone = '+00:00'.

    The web layer is responsible for converting
    stored UTC timestamps into the club timezone.

    Mixing local times and UTC in this storage
    convention would produce incorrect reporting.


=============================================================================
7. Store CLASS - THE DATABASE ACCESS INTERFACE
=============================================================================

The class begins with:

    class Store:

        def __init__(self, db: Database):
            self.db = db

The constructor receives a Database object.

Store retains this database abstraction
for performing SQL operations.

Examples of database operations used:

    self.db.execute(...)

        Execute an INSERT and return the
        database abstraction's result.

    self.db.update(...)

        Execute an UPDATE.

    self.db.query(...)

        Retrieve multiple records.

    self.db.one(...)

        Retrieve one record.

    self.db.scalar(...)

        Retrieve a single value.

IMPORTANT:

    Store does not manage the LangGraph
    checkpoint connection.

    That responsibility belongs to the
    separate PyMySQLSaver integration.


=============================================================================
8. AI EMPLOYEE ROSTER MANAGEMENT
=============================================================================

The first group of methods manages
the registered AI employee roster.

METHOD: ensure_roster(employees)

PURPOSE:

    Register the current Employee definitions
    in the ai_employee table.

For each employee, the method executes
an INSERT with an ON DUPLICATE KEY UPDATE.

EXAMPLE:

    Employee:

        code:
            replenisher

        name:
            Rex

        title:
            AI Stores Replenisher

        client_id:
            ai-replenisher

The persisted employee display name becomes:

    Rex - AI Stores Replenisher

If the employee already exists,
its name and client_id are updated.

IMPORTANT:

    The method does not explicitly overwrite
    an existing employee's enabled flag.

    It allows registration metadata to be
    synchronized without directly toggling
    operational enablement.


9. roster_rows() - READ REGISTERED EMPLOYEES
-----------------------------------------------------------------------------
The method executes:

    SELECT * FROM ai_employee

It returns a dictionary keyed by employee code.

CONCEPTUAL RESULT:

    {
        "replenisher": {
            "code": "replenisher",
            "name": "Rex - AI Stores Replenisher",
            "client_id": "ai-replenisher",
            "enabled": 1
        }
    }

BUSINESS PURPOSE:

    Allow the application to inspect registered
    AI employees and their stored configuration.

The actual returned fields depend on
the ai_employee table schema.


10. is_enabled() AND set_enabled()
-----------------------------------------------------------------------------
is_enabled(code) checks whether an employee
is currently enabled.

EXAMPLE:

    store.is_enabled("replenisher")

POSSIBLE RESULT:

    True

The method reads:

    SELECT enabled
    FROM ai_employee
    WHERE code = ...

set_enabled() changes the stored enablement state.

EXAMPLE:

    store.set_enabled(
        "replenisher",
        False,
        "admin"
    )

The method updates:

    enabled
    updated_by

BUSINESS PURPOSE:

    Allow the application to activate
    or deactivate AI employees.

IMPORTANT:

    set_enabled() does not independently
    verify whether the actor has
    administrative permissions.

    Authorization belongs to the
    calling application layer.

    Disabling an employee does not,
    in this method, cancel an already
    executing run.


=============================================================================
11. WORKLIST FINGERPRINT MANAGEMENT
=============================================================================

The Store provides:

    fingerprint(code)

    set_fingerprint(code, value)

These methods read and update:

    ai_employee.watch_fingerprint

BUSINESS PURPOSE:

    Support employee-specific change detection.

For Rex, the scheduler periodically
recalculates the inventory replenishment worklist.

The fingerprint represents selected
business information from that worklist.

The scheduler compares the new fingerprint
with the stored fingerprint.

EXAMPLE:

    Previous fingerprint:

        Hash representing 40 bags of horse feed.

    Current fingerprint:

        Same hash.

    Result:

        No new AI investigation required.

If the fingerprint changes,
the watch mechanism may initiate another run.

IMPORTANT:

    Store only saves and retrieves fingerprints.

    The employee prepares the worklist
    and calculates its fingerprint.

    scheduler.py determines whether
    a new run should start.


=============================================================================
12. create_run() - CREATE A NEW WORK ASSIGNMENT
=============================================================================

FUNCTION:

    create_run(
        code,
        trigger_type,
        triggered_by,
        model
    ) -> tuple[int, str]

PURPOSE:

    Create a new operational run record.

The method generates a LangGraph thread ID:

    wf-<employee_code>-<random identifier>

It uses:

    uuid.uuid4().hex[:20]

to generate a random identifier fragment.

EXAMPLE:

    Employee:
        replenisher

    Illustrative thread ID:

        wf-replenisher-a1b2c3d4e5f607182930

The method inserts a run record containing:

    employee_code
    trigger_type
    triggered_by
    thread_id
    model

It also updates:

    ai_employee.last_run_at

using utcnow().

RETURN VALUES:

    run_id

        Database identifier of the new run.

    thread_id

        LangGraph thread identifier.

EXAMPLE:

    run_id, thread_id = store.create_run(
        "replenisher",
        "SCHEDULE",
        "schedule",
        "configured-claude-model"
    )

BUSINESS PURPOSE:

    Give every AI employee execution
    a distinct operational identity.

IMPORTANT:

    A run_id identifies the Workforce run record.

    A thread_id identifies the associated
    LangGraph checkpoint history.

    They serve different purposes.


=============================================================================
13. run() - RETRIEVE A RUN
=============================================================================

FUNCTION:

    run(run_id)

PURPOSE:

    Retrieve the operational record
    for a particular Workforce run.

EXAMPLE:

    run = store.run(125)

The method executes a SELECT using
the supplied run identifier.

If a matching row exists:

    Return the run dictionary.

Otherwise:

    Return None, according to the Database
    abstraction's one-row retrieval behavior.


=============================================================================
14. set_run() - UPDATE ALLOWED RUN FIELDS
=============================================================================

FUNCTION:

    set_run(run_id, **fields)

PURPOSE:

    Update selected operational columns
    of an existing run.

The module declares:

    RUN_COLUMNS = {
        "status",
        "facts_json",
        "proposal_json",
        "summary",
        "error",
        "rounds",
        "finished_at"
    }

Only these fields can be updated
through set_run().

EXAMPLE:

    store.set_run(
        125,
        status="WAITING_APPROVAL"
    )

ANOTHER EXAMPLE:

    store.set_run(
        125,
        status="COMPLETED",
        summary="Replenishment completed",
        finished_at=utcnow()
    )

TECHNICAL PURPOSE:

    Restrict dynamically constructed UPDATE
    statements to an explicit column allowlist.

If an unsupported field is supplied:

    ValueError is raised.

EXAMPLE:

    store.set_run(
        125,
        imaginary_column="value"
    )

RESULT:

    ValueError

IMPORTANT:

    Values are passed as SQL parameters.

    Column names are generated only
    after validation against RUN_COLUMNS.

    This is an important safeguard for
    dynamic SQL construction.


=============================================================================
15. active_run() - CHECK FOR ONGOING WORK
=============================================================================

FUNCTION:

    active_run(code)

PURPOSE:

    Determine whether an employee currently
    has a run in RUNNING status.

The query selects the latest matching run:

    WHERE employee_code = ...
      AND status = 'RUNNING'

BUSINESS EXAMPLE:

    Rex is already executing run 125.

    A new scheduled execution is requested.

    runner.py calls:

        store.active_run("replenisher")

If an active run is found,
Engine.start() raises RunBusy.

IMPORTANT IMPLEMENTATION DETAIL:

    This method checks RUNNING only.

    A run in WAITING_APPROVAL is not returned.

    Therefore, a paused approval run does not
    necessarily prevent a new employee run
    through this particular check.

    Additional controls may exist elsewhere.


=============================================================================
16. fail_stale_runs() - DETECT ABANDONED RUNS
=============================================================================

FUNCTION:

    fail_stale_runs(
        older_than_minutes=120
    ) -> int

PURPOSE:

    Mark RUNNING records as FAILED when
    their updated_at timestamp is older
    than the configured threshold.

DEFAULT:

    120 minutes.

The method updates matching runs with:

    status = FAILED

    error =
        "The process running it stopped before it finished."

    finished_at = current UTC time

EXAMPLE:

    Run 125 remains RUNNING.

    Its updated_at timestamp is older
    than two hours.

    The cleanup operation marks it FAILED.

BUSINESS PURPOSE:

    Prevent abandoned operational run records
    from appearing active indefinitely.

IMPORTANT:

    The code uses age of updated_at.

    It does not independently check whether
    the originating operating-system process
    is still alive.

    A legitimate long-running task with an
    old updated_at timestamp could therefore
    be classified as stale.

    The function does not automatically
    reconstruct or resume failed graph runs.


=============================================================================
17. step() - RECORD WORKFLOW MILESTONES
=============================================================================

FUNCTION:

    step(run_id, node, title, detail=None)

PURPOSE:

    Insert a significant execution event
    into the step table.

EXAMPLE:

    store.step(
        125,
        "prepare",
        "Inventory worklist prepared",
        "Two items need replenishment"
    )

OTHER POSSIBLE NODES:

    agent
    plan
    execute
    approval
    escalation
    report
    error

BUSINESS PURPOSE:

    Provide an understandable sequence
    of activities performed during a run.

REAL-LIFE ANALOGY:

    A project manager maintains a work journal:

        09:00 - Investigation started.

        09:02 - Inventory facts prepared.

        09:04 - Proposal evaluated.

        09:05 - Buyer approval requested.

        13:10 - Approval recorded.

        13:11 - ERP action completed.

The step table provides similar
operational traceability.

IMPORTANT:

    step() records information supplied
    by its caller.

    It does not independently verify
    the business event being described.


=============================================================================
18. tool_call() - RECORD AI INVESTIGATION ACTIVITY
=============================================================================

FUNCTION:

    tool_call(run_id, round_no, o) -> int

PURPOSE:

    Persist one ToolOutcome produced
    by engine/executor.py.

The stored information includes:

    run_id
    round_no
    tool_use_id
    tool_name
    module_code
    arguments
    status
    result_rows
    result_json
    error
    duration_ms

EXAMPLE:

    Rex invokes:

        price_history

    for:

        HORSE-FEED-001

The tool execution record can include:

    Tool:
        price_history

    ERP module:
        PROCUREMENT

    Status:
        OK

    Result rows:
        5

    Duration:
        120 milliseconds

BUSINESS PURPOSE:

    Support investigation traceability.

    Operational reviewers can determine
    which tools Rex requested and whether
    those tools completed successfully.

IMPORTANT:

    result_json is taken from
    ToolOutcome.stored_json.

    executor.py may truncate this stored
    representation before passing it to Store.

    Therefore, the tool_call table does
    not necessarily contain the complete
    original ERP response.


=============================================================================
19. usage() - RECORD ANTHROPIC TOKEN USAGE AND COST
=============================================================================

FUNCTION:

    usage(
        run_id,
        code,
        model,
        round_no,
        usage,
        cost,
        stop_reason,
        request_id,
        latency_ms
    )

PURPOSE:

    Persist usage and cost information
    for a model interaction.

The method inserts into:

    llm_usage

RECORDED INFORMATION:

    Employee code.
    Run identifier.
    Model identifier.
    Investigation round.
    Input tokens.
    Output tokens.
    Cache creation tokens.
    Cache read tokens.
    Estimated cost in USD.
    Model stop reason.
    Request identifier.
    Model latency.

BUSINESS EXAMPLE:

    Rex makes three Claude requests
    during an inventory investigation.

    Each response has its own token
    usage and estimated cost.

The records can support reporting such as:

    AI cost per employee.

    AI cost per run.

    Total input and output tokens.

    Prompt-cache utilization.

    Model response latency.

IMPORTANT:

    Store records the supplied cost.

    The cost calculation is performed
    outside this method by Usage and
    the model configuration.

    These values are operational
    cost estimates, not necessarily
    reconciled provider invoices.


=============================================================================
20. HUMAN APPROVALS - THE APPROVAL REGISTER
=============================================================================

The approval methods support
Human-in-the-Loop governance.

They include:

    create_approval()
    approval()
    approvals_of_run()
    pending_of_run()
    decide()
    due_for_escalation()
    mark_escalated()
    due_for_expiry()
    expire()
    runs_needing_resume()

These methods maintain the state
of approval requests associated
with AI-generated business actions.

REAL-LIFE ANALOGY:

    A Procurement department maintains
    a register of requisitions awaiting
    authorized buyer decisions.

Each request records:

    What was proposed.

    Why approval is needed.

    Who is authorized to approve.

    Whether it is still pending.

    Who made the decision.

    Whether the proposal was edited.

    When the deadline expires.

The approval table provides
this operational information.


=============================================================================
21. create_approval() - REQUEST HUMAN AUTHORIZATION
=============================================================================

PURPOSE:

    Create an approval record
    for a PlannedAction.

The method records:

    Run ID.
    Action key.
    Employee code.
    Action kind.
    Action title.
    Summary.
    Approval reasons.
    Proposed payload.
    Estimated amount.
    Required approval role.
    Escalation deadline.
    Expiration deadline.

DEADLINE CALCULATIONS:

    escalate_at:

        utcnow() + configured escalation minutes.

    expires_at:

        utcnow() + configured expiration hours.

EXAMPLE:

    Rex proposes a requisition worth $1,250.

    AUTO_LIMIT is $750.

    Buyer approval is required.

    Required role:

        PROCUREMENT_MANAGE

    Escalation period:

        240 minutes.

    Expiration period:

        72 hours.

The Store creates an approval request.

IMPORTANT IDEMPOTENCY FEATURE:

    The method uses:

        INSERT IGNORE

    It then retrieves the approval ID using:

        run_id + action_key

The method is intended to avoid creating
duplicate approval records when the same
graph node is executed again.

This relies on the database enforcing
the appropriate uniqueness constraint
for the run/action-key combination.


=============================================================================
22. APPROVAL LOOKUP METHODS
=============================================================================

approval(approval_id):

    Retrieves one approval record.

approvals_of_run(run_id):

    Retrieves all approvals belonging
    to a run, ordered by approval ID.

pending_of_run(run_id):

    Counts approvals still in PENDING status.

EXAMPLE:

    Run 125 contains three approvals.

        Approval A: APPROVED
        Approval B: REJECTED
        Approval C: PENDING

    pending_of_run(125)

    Returns:

        1

BUSINESS PURPOSE:

    Help graph.py determine whether
    the workflow must continue waiting
    for human decisions.

The workflow can finish only when its
remaining approval requirements
have been resolved.


=============================================================================
23. decide() - RECORD APPROVAL OR REJECTION
=============================================================================

FUNCTION:

    decide(
        approval_id,
        status,
        username,
        name,
        comment,
        edited_payload
    ) -> bool

PURPOSE:

    Record a human decision against
    a pending approval.

The update stores:

    status
    decided_by
    decided_name
    decided_at
    decision_comment
    edited_payload

The SQL includes:

    WHERE id = ...
      AND status = 'PENDING'

This condition is important.

Only an approval still marked PENDING
can be updated through this method.

FIRST DECISION WINS:

    If two approvers attempt to decide
    the same approval at nearly the same time,
    the first successful database update
    changes its status.

    The later update no longer matches
    status = PENDING.

RETURN VALUE:

    True:
        Exactly one record was updated.

    False:
        No matching pending approval
        was updated.

EXAMPLE:

    store.decide(
        approval_id=42,
        status="APPROVED",
        username="buyer01",
        name="Procurement Buyer",
        comment="Approved with revised quantity",
        edited_payload=updated_payload
    )

IMPORTANT:

    The method does not independently
    authenticate the username.

    It also does not verify that status
    belongs to an approved set of values.

    The surrounding approval controller
    must enforce authentication,
    authorization, and allowed decisions.

    The database may impose additional
    status constraints depending
    on its schema.


=============================================================================
24. BUYER-EDITED PAYLOADS
=============================================================================

The decide() method can persist:

    edited_payload

This allows the final approved action
to differ from the original AI proposal.

BUSINESS EXAMPLE:

    Rex proposes:

        Horse Feed: 60 bags.

    Procurement buyer decides:

        Only 45 bags are required.

The approval interface uses the employee's
apply_edits() function to prepare the
revised payload.

The revised payload can be saved
in the approval record.

When graph.py resumes:

    apply_decisions()

reads the approved payload.

The graph then uses those values
when executing the action.

IMPORTANT:

    Store records the edited payload.

    It does not independently validate
    whether edited quantities satisfy
    Procurement business rules.


=============================================================================
25. ESCALATION METHODS
=============================================================================

due_for_escalation():

    Finds approvals where:

        status = PENDING

        escalated_at IS NULL

        escalate_at <= current UTC time

mark_escalated():

    Sets escalated_at for a qualifying
    pending approval.

It returns True only when the update
affects exactly one row.

BUSINESS EXAMPLE:

    A Procurement approval was created
    at 09:00.

    Escalation threshold:
        Four hours.

    At 13:00 or later,
    the approval becomes eligible
    for escalation.

scheduler.py invokes these Store methods.

IMPORTANT:

    mark_escalated() records the timestamp.

    It does not itself send an escalation
    email or notification.

    scheduler.py separately records
    related activity and run history.


=============================================================================
26. EXPIRATION METHODS
=============================================================================

due_for_expiry():

    Finds pending approvals whose
    expiration deadline has passed.

expire():

    Changes a pending approval to:

        EXPIRED

The method also records:

    decided_at
    decided_by = "system"
    decided_name = "Expired - nobody decided in time"

The update succeeds only while
the approval remains PENDING.

BUSINESS PURPOSE:

    Prevent approval requests from
    remaining actionable indefinitely.

EXAMPLE:

    Rex requests buyer approval.

    No decision arrives within 72 hours.

    The scheduler identifies the request.

    Store marks the approval EXPIRED.

    The Engine requests workflow resumption.

    graph.py records that the action
    will not be carried out.

IMPORTANT:

    An expired approval is not an approval.

    The expiration method does not
    authorize execution of the action.


=============================================================================
27. runs_needing_resume() - RECOVER UNFINISHED WORK
=============================================================================

PURPOSE:

    Find paused runs that have a recorded
    approval decision but no corresponding
    action record.

The SQL joins:

    run
    approval
    action

It selects distinct runs where:

    Run status:
        WAITING_APPROVAL

    Approval status:
        Not PENDING

    Matching action:
        Does not exist

BUSINESS EXAMPLE:

    A buyer approves a requisition.

    The approval is saved in MySQL.

    The web process stops before
    the LangGraph run resumes.

The approval decision exists,
but there is no recorded execution action.

The sweeper calls:

    runs_needing_resume()

and receives the affected run ID.

scheduler.py then calls:

    engine.resume(run_id, "sweeper")

BUSINESS BENEFIT:

    Previously recorded approval decisions
    can be discovered for recovery.

IMPORTANT LIMITATION:

    This method specifically looks for
    decided approvals without matching
    action records.

    It does not identify every possible
    interrupted or inconsistent workflow.

    Runs that already have an action record,
    even one marked EXECUTING or FAILED,
    do not match this recovery condition.


=============================================================================
28. ACTIONS - THE BUSINESS EXECUTION REGISTER
=============================================================================

The action methods include:

    action()
    begin_action()
    finish_action()

They maintain records of business
execution attempts.

For Rex, an action may represent:

    Creating a purchase requisition
    through the Procurement REST API.

The action table helps answer:

    What was going to be executed?

    Was execution attempted?

    Which technical identity was used?

    Was the action automatically permitted
    or approved by a person?

    Did the action succeed?

    Which ERP reference was returned?

    Was an error recorded?


=============================================================================
29. action() - CHECK FOR AN EXISTING ACTION
=============================================================================

FUNCTION:

    action(run_id, key)

PURPOSE:

    Retrieve an action record
    using the run identifier and
    business action key.

EXAMPLE:

    store.action(
        125,
        "requisition"
    )

The graph uses this method before
attempting execution.

BUSINESS PURPOSE:

    Detect whether the action has
    already been recorded.

This supports the graph's attempt
to avoid blindly executing
the same business action twice.


=============================================================================
30. begin_action() - RECORD BEFORE EXECUTING
=============================================================================

PURPOSE:

    Insert an execution record
    before calling the external ERP.

DEFAULT STATUS:

    EXECUTING

The method records:

    Run ID.
    Action key.
    Approval ID.
    Employee code.
    Keycloak client ID.
    Action kind.
    Execution mode.
    Action title.
    Execution status.
    Request payload.
    Estimated amount.

EXAMPLE:

    Rex is about to create a requisition.

    Before the Procurement POST request,
    the graph invokes begin_action().

The action record indicates:

    An execution was initiated.

The external ERP call happens afterward.

IMPORTANT ARCHITECTURAL PRINCIPLE:

    Record execution intent before
    performing an external business write.

This helps the Engine detect
possibly interrupted execution attempts.


31. WHY RECORD-BEFORE-EXECUTION MATTERS
-----------------------------------------------------------------------------
Consider a failure scenario.

STEP 1:

    The Engine records an action
    with status EXECUTING.

STEP 2:

    The Engine sends a Procurement
    requisition creation request.

STEP 3:

    The ERP successfully creates
    the purchase requisition.

STEP 4:

    The Python process crashes
    before the action record
    can be marked DONE.

The Workforce database may show:

    EXECUTING

But the ERP may already contain
the purchase requisition.

Blindly retrying the POST could
create a duplicate requisition.

The graph therefore checks
for an existing action record.

If an old action remains EXECUTING,
the current graph logic treats it
as an uncertain execution result
and records a failure requiring
manual ERP verification.

IMPORTANT:

    This is a duplicate-execution
    risk-reduction mechanism.

    It is not a mathematical guarantee
    of exactly-once execution.

    Stronger guarantees require suitable
    idempotency and transaction controls
    in the external ERP.


=============================================================================
32. begin_action() AND DUPLICATE PROTECTION
=============================================================================

The method attempts an INSERT.

If MySQL raises:

    pymysql.err.IntegrityError

the method returns:

    None

The intended behavior is:

    If a matching action has already
    been inserted, do not initiate
    another execution.

The function relies on the database
to reject conflicting inserts.

IMPORTANT:

    The effectiveness of this mechanism
    depends on the actual unique
    constraints defined on the action table.

    The Python code alone does not
    establish those database constraints.

    The method catches any PyMySQL
    IntegrityError from the INSERT and
    treats it as a non-started action,
    not solely duplicate-key errors.


=============================================================================
33. finish_action() - RECORD EXECUTION OUTCOME
=============================================================================

FUNCTION:

    finish_action(
        action_id,
        status,
        erp_reference,
        response,
        error
    )

PURPOSE:

    Update the existing action record
    after an execution attempt.

The method records:

    Final status.
    ERP reference.
    Serialized ERP response.
    Error information.

EXAMPLE - SUCCESS:

    status:
        DONE

    erp_reference:
        PR-2026-00125

    response:
        ERP requisition response.

    error:
        None

EXAMPLE - FAILURE:

    status:
        FAILED

    erp_reference:
        None

    error:
        Procurement API request failed.

BUSINESS PURPOSE:

    Connect the proposed Workforce action
    to the actual ERP transaction outcome.

IMPORTANT:

    finish_action() records an outcome
    supplied by its caller.

    It does not call the ERP
    to independently verify the result.


=============================================================================
34. document() - RECORD GENERATED BUSINESS DOCUMENTS
=============================================================================

FUNCTION:

    document(run_id, action_id, code, d)

PURPOSE:

    Save a document associated with
    an AI employee's recorded action.

The document table includes:

    Document kind.
    Related party.
    Party name.
    Recipient.
    Subject.
    Body.
    Communication channel.
    Monetary amount.
    Related references.

EXAMPLE:

    A future Collections Officer may
    prepare a payment reminder letter.

The document record may contain:

    Kind:
        LETTER

    Recipient:
        Customer email address.

    Subject:
        Outstanding account reminder.

    Body:
        Prepared correspondence.

    Channel:
        EMAIL

IMPORTANT:

    The default document kind is LETTER.

    This method saves document content
    to the Workforce database.

    It does not independently send
    the email, print a letter,
    or transmit the document.

    Those operations would require
    separate delivery functionality.


=============================================================================
35. activity() - RECORD HUMAN AND SYSTEM ACTIVITY
=============================================================================

FUNCTION:

    activity(
        actor,
        actor_name,
        event,
        code=None,
        run_id=None,
        approval_id=None,
        detail=None
    )

PURPOSE:

    Record a significant human
    or system activity.

The method inserts into:

    activity

EXAMPLE:

    store.activity(
        actor="system",
        actor_name="Workforce engine",
        event="ESCALATED",
        code="replenisher",
        run_id=125,
        approval_id=42,
        detail="Buyer approval overdue"
    )

OTHER EXAMPLE EVENT TYPES:

    EXPIRED

    Administrative enablement changes,
    if callers choose to record them.

    Approval-related activities,
    if callers explicitly invoke activity().

IMPORTANT:

    The event is supplied by the caller.

    Store does not automatically record
    every operation as an activity event.

    For example, set_enabled() updates
    the employee row but does not itself
    invoke activity().

    A complete audit history depends on
    all relevant callers recording the
    appropriate events.


=============================================================================
36. END-TO-END BUSINESS EXAMPLE - REX REPLENISHMENT
=============================================================================

Assume Rex is scheduled to investigate
inventory shortages at the Turf Club.

STEP 1 - EMPLOYEE REGISTRATION

    ensure_roster()

    Rex is registered in ai_employee.

STEP 2 - SCHEDULED RUN

    scheduler.py triggers:

        Engine.start()

STEP 3 - CREATE WORKFORCE RUN

    create_run()

    A new run_id and LangGraph thread_id
    are recorded.

STEP 4 - PREPARE INVENTORY FACTS

    graph.py invokes Rex's prepare().

    The run facts are persisted using:

        set_run()

    A preparation milestone is recorded:

        step()

STEP 5 - CLAUDE INVESTIGATION

    Claude requests inventory and
    procurement investigation tools.

STEP 6 - TOOL EXECUTION RECORDS

    executor.py processes the requests.

    Store records each outcome through:

        tool_call()

STEP 7 - ANTHROPIC USAGE

    Each model interaction produces
    token and cost information.

    Store records this through:

        usage()

STEP 8 - STRUCTURED PROPOSAL

    Claude submits a replenishment proposal.

    The graph stores proposal information
    using set_run().

STEP 9 - DETERMINISTIC PLANNING

    Rex's plan() applies company policies.

    The graph records the decision
    using step().

STEP 10 - BUYER APPROVAL REQUIRED

    If the requisition exceeds permitted
    autonomy thresholds:

        create_approval()

    creates an approval record.

STEP 11 - HUMAN DECISION

    The Procurement buyer approves
    or rejects the request.

    decide() records the decision.

STEP 12 - GRAPH RESUMPTION

    runner.py resumes the saved
    LangGraph workflow.

STEP 13 - RECORD EXECUTION INTENT

    Before the ERP write:

        begin_action()

    records the intended transaction.

STEP 14 - ERP EXECUTION

    Rex's execute() submits the
    Procurement requisition.

STEP 15 - RECORD THE ERP RESULT

    finish_action() stores the outcome.

STEP 16 - FINAL RUN SUMMARY

    The graph uses:

        set_run()
        step()

    to record completion and reporting.

BUSINESS RESULT:

    The Workforce database contains a
    traceable chain connecting:

        Employee
           |
           v
        Run
           |
           v
        Investigation
           |
           v
        Proposal
           |
           v
        Approval
           |
           v
        Action
           |
           v
        ERP Result


=============================================================================
37. HOW STORE SUPPORTS HUMAN-IN-THE-LOOP GOVERNANCE
=============================================================================

A human approval is not simply a
Boolean value stored in memory.

The approval record contains:

    The proposed business action.

    The required approver role.

    The reason approval was necessary.

    The original payload.

    The estimated monetary amount.

    The decision maker.

    The decision timestamp.

    The decision comments.

    Any edited business payload.

    Escalation and expiration deadlines.

This supports more accountable
business processing than merely
asking an LLM:

    "Should this transaction be approved?"

The LLM's recommendation and the
human's authorization remain
separate business events.


=============================================================================
38. HOW STORE SUPPORTS OPERATIONAL COST TRANSPARENCY
=============================================================================

The llm_usage table associates
model usage with individual runs
and employees.

A business can potentially analyze:

    Total estimated AI model cost.

    Model cost by department.

    Cost by AI employee.

    Cost per completed workflow.

    Token usage trends.

    Prompt caching effectiveness.

    Average model response latency.

These metrics can be combined
with operational outcomes recorded
in the run and action tables.

EXAMPLE:

    Rex completes 100 requisition workflows.

    Total estimated model cost:
        $12.00

    Estimated processing effort saved:
        20 minutes per completed action.

The organization could compare the
configured labor-time estimate with
model processing cost.

IMPORTANT:

    Store supplies the records.

    It does not itself calculate
    workforce return on investment
    or validate labor savings.


=============================================================================
39. DATABASE CONCURRENCY AND IDEMPOTENCY
=============================================================================

The Store implementation includes
several database-oriented controls.

A. FIRST DECISION WINS

    decide() updates an approval only
    while it remains PENDING.

B. APPROVAL DUPLICATE PREVENTION

    create_approval() uses INSERT IGNORE
    and retrieves records by run/action key.

C. ACTION DUPLICATE PREVENTION

    begin_action() attempts an INSERT
    and handles IntegrityError.

D. RESTRICTED RUN UPDATES

    set_run() validates column names
    against RUN_COLUMNS.

E. CONDITIONAL ESCALATION

    mark_escalated() only updates
    a qualifying pending approval.

F. CONDITIONAL EXPIRATION

    expire() only changes approvals
    still marked PENDING.

IMPORTANT:

    These controls depend in part
    on MySQL atomic statement behavior
    and the database schema.

    The Store class does not implement
    distributed transactions covering
    both MySQL and external ERP APIs.

    It also does not independently
    provide a cluster-wide employee
    start lock.


=============================================================================
40. SECURITY AND AUDIT CONSIDERATIONS
=============================================================================

The Store records operational information
that can be sensitive.

Examples include:

    Employee technical client identifiers.

    ERP investigation arguments.

    Tool result data.

    AI-generated proposals.

    Human decision details.

    Business transaction payloads.

    ERP response information.

    Document recipients and content.

Therefore, production governance should
consider access permissions and retention.

IMPORTANT IMPLEMENTATION BOUNDARIES:

    Store does not authenticate users.

    Store does not verify approver roles.

    Store does not redact personally
    identifiable or confidential fields.

    Store does not encrypt individual
    JSON payload fields.

    Store does not define retention
    or deletion policies.

    Store does not independently validate
    that every activity has been audited.

These responsibilities require appropriate
database, application, and operational controls.

The existence of an activity table does not
by itself establish regulatory compliance.


=============================================================================
41. FUNCTIONAL RESPONSIBILITY MATRIX
=============================================================================

METHOD / COMPONENT       RESPONSIBILITY
-----------------------------------------------------------------------------
utcnow()                  Generate UTC timestamps.

Store.__init__()          Retain the Database dependency.

ensure_roster()           Register employee definitions.

roster_rows()             Retrieve registered AI employees.

is_enabled()              Check employee enablement.

set_enabled()             Enable or disable an employee.

fingerprint()             Retrieve watch fingerprint.

set_fingerprint()         Update watch fingerprint.

create_run()              Create a Workforce run record.

run()                     Retrieve a run by identifier.

set_run()                 Update permitted run fields.

active_run()              Find latest RUNNING employee run.

fail_stale_runs()         Mark old RUNNING runs FAILED.

step()                    Record workflow milestones.

tool_call()               Record AI tool execution details.

usage()                   Record LLM tokens, cost, and latency.

create_approval()         Create human approval requests.

approval()                Retrieve an approval.

approvals_of_run()        Retrieve approvals for a run.

pending_of_run()          Count pending approvals.

decide()                  Record a human decision.

due_for_escalation()      Find overdue pending approvals.

mark_escalated()          Record escalation timestamp.

due_for_expiry()          Find expired pending approvals.

expire()                  Mark pending approval EXPIRED.

runs_needing_resume()     Find decided but unprocessed runs.

action()                  Retrieve a recorded action.

begin_action()            Record an action before ERP execution.

finish_action()           Record ERP execution outcome.

document()                Persist generated document data.

activity()                Record human or system activity.


=============================================================================
42. IMPORTANT IMPLEMENTATION CHARACTERISTICS
=============================================================================

A. RELATIONAL PERSISTENCE

    Operational records are stored through
    a MySQL-backed Database abstraction.

B. UTC TIMESTAMP CONVENTION

    Application-generated timestamps
    use UTC values without tzinfo.

C. EMPLOYEE REGISTRATION

    Existing employees are updated
    using an upsert operation.

D. RUN IDENTITY

    Every new run receives a database ID
    and a distinct LangGraph thread ID.

E. RUN STATUS MANAGEMENT

    Store updates operational statuses
    through restricted set_run fields.

F. WATCH SUPPORT

    Fingerprints support deterministic
    worklist change detection.

G. INVESTIGATION TRACEABILITY

    Tool calls are recorded with arguments,
    results, status, and duration.

H. MODEL COST RECORDING

    Token counts and estimated USD costs
    are persisted by model interaction.

I. APPROVAL DECISION CONTROL

    Only PENDING approvals can be
    decided or expired through the
    corresponding conditional updates.

J. RECOVERY SUPPORT

    runs_needing_resume() identifies
    certain approval-processing gaps.

K. EXECUTION INTENT RECORDING

    Actions are inserted before the
    external ERP write is attempted.

L. NO DIRECT ERP EXECUTION

    Store does not send HTTP requests
    to business ERP services.

M. NO MODEL INVOCATION

    Store does not call Anthropic Claude.

N. NO DIRECT SCHEDULING

    Store does not register APScheduler jobs.

O. NO LANGGRAPH CHECKPOINT MANAGEMENT

    PyMySQLSaver manages checkpoints
    separately from Store.

P. NO AUTOMATIC RETENTION POLICY

    The module does not implement
    archival or deletion of old records.


=============================================================================
43. FINAL FUNCTIONAL AND ARCHITECTURAL SUMMARY
=============================================================================

store.py is the persistent operational
record-keeping component of the
Enterprise AI Workforce.

It records:

    1. AI employee registration and status.

    2. Individual employee workflow runs.

    3. Significant processing milestones.

    4. AI investigation tool executions.

    5. Anthropic token usage and model costs.

    6. Human approval requests and decisions.

    7. Approval escalation and expiration.

    8. Business action execution attempts.

    9. External ERP transaction outcomes.

   10. Generated business documents.

   11. Human and system activity records.

   12. Worklist fingerprints for watch monitoring.

BUSINESS BENEFIT:

    Provides traceability into what AI employees
    investigated, recommended, and executed.

    Supports management visibility into
    human approvals, failures, and costs.

TECHNICAL BENEFIT:

    Centralizes operational database operations
    used by the Workforce Engine.

    Supports concurrency safeguards,
    execution recovery, and audit-oriented history.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    An enterprise AI employee must not simply
    perform actions and forget what happened.

    Its operational history should make it
    possible to understand:

        WHO initiated the work.

        WHAT business information was investigated.

        WHY an action was proposed.

        WHICH policies required human intervention.

        WHO recorded the approval decision.

        WHAT action was attempted.

        WHETHER the ERP operation succeeded.

        HOW MUCH model processing was consumed.

    AI reasoning occurs in the model.

    Business workflows execute through LangGraph.

    Deterministic Python implements business policy.

    Keycloak and ERP services enforce authorization.

    Store preserves the operational records
    required to understand and manage that work.

=============================================================================
"""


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

    def api_exchange(self, run_id: int, code: str, round_no: int, ex, max_bytes: int) -> int:
        """One captured HTTP exchange with the Messages API (platform/capture.py), stored exactly as it travelled."""
        def text(raw: bytes) -> str:
            body = raw[:max_bytes].decode("utf-8", errors="replace")
            return body + (f"\n\n[truncated: {len(raw) - max_bytes} more bytes]" if len(raw) > max_bytes else "")
        response = ex.response_bytes()
        request_id = ex.response_headers.get("request-id") or ex.response_headers.get("x-request-id")
        return self.db.execute(
            "INSERT INTO api_exchange (run_id, employee_code, round_no, attempt, started_at, duration_ms, method, url, request_headers, "
            "request_body, request_bytes, status_code, response_headers, response_body, response_bytes, request_id, error) "
            "VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (run_id, code, round_no, ex.attempt, ex.started_at, ex.duration_ms, ex.method[:10], ex.url[:500], to_json(ex.request_headers),
             text(ex.request_body), len(ex.request_body), ex.status, to_json(ex.response_headers) if ex.status is not None else None,
             text(response) if ex.chunks else None, len(response), (request_id or None) and request_id[:100],
             (ex.error or None) and ex.error[:1000]))

    def http_exchange(self, run_id: int, code: str, call, max_bytes: int) -> int:
        """One captured HTTP call to the ERP or Keycloak (platform/wire.py), secrets already redacted."""
        def text(raw: bytes) -> str | None:
            if not raw:
                return None
            body = raw[:max_bytes].decode("utf-8", errors="replace")
            return body + (f"\n\n[truncated: {len(raw) - max_bytes} more bytes]" if len(raw) > max_bytes else "")
        request_id = call.request_headers.get("X-Request-Id")
        return self.db.execute(
            "INSERT INTO http_exchange (run_id, employee_code, target, phase, tool_use_id, tool_name, action_key, started_at, "
            "duration_ms, method, url, request_headers, request_body, request_bytes, auth_claims, status_code, response_headers, "
            "response_body, response_bytes, request_id, error) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (run_id, code, call.target[:20], (call.phase or None) and call.phase[:40], (call.tool_use_id or None) and call.tool_use_id[:100],
             (call.tool_name or None) and call.tool_name[:80], (call.action_key or None) and call.action_key[:120], call.started_at,
             call.duration_ms, call.method[:10], call.url[:1000], to_json(dict(call.request_headers)), text(call.request_body),
             len(call.request_body), to_json(call.auth_claims) if call.auth_claims else None, call.status,
             to_json(dict(call.response_headers)) if call.status is not None else None, text(call.response_body),
             len(call.response_body), (request_id or None) and request_id[:100], (call.error or None) and call.error[:1000]))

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
