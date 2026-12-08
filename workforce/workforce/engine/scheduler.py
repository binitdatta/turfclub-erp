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

from ..platform.wire import buffer_scope, step
from .runner import Engine, RunBusy


"""
=============================================================================
FUNCTIONAL AND ARCHITECTURAL DOCUMENTATION
Module: workforce/engine/scheduler.py
Component: Enterprise AI Workforce - Scheduling and Monitoring Engine
Purpose: Coordinate AI Employee Schedules, ERP Change Detection,
         Approval Escalation, Recovery, and Scheduler Leader Election
=============================================================================

1. THE BIG PICTURE - WHY DOES AN AI WORKFORCE NEED A SCHEDULER?
-----------------------------------------------------------------------------
Imagine a Turf Club that employs several human workers.

The Stores Replenisher checks inventory regularly.

The Collections Officer reviews outstanding receivables
at the beginning of each working day.

The Procurement Buyer reviews purchase requisitions
that require management approval.

The Operations Manager monitors overdue decisions.

These employees do not all perform the same activity
at the same time.

Some work according to a schedule.

Others respond when business conditions change.

Some activities require immediate attention, while
others must wait for a human decision.

An Enterprise AI Workforce has similar operational requirements.

It needs a mechanism to determine:

    - WHEN each AI employee should start working.

    - HOW OFTEN business conditions should be checked.

    - WHETHER something has changed since the last investigation.

    - WHEN outstanding human approvals should be escalated.

    - WHEN an approval request should expire.

    - HOW previously interrupted workflows should resume.

    - WHICH application process is responsible for scheduling.

scheduler.py provides this operational coordination.

It allows registered AI employees to operate according
to defined schedules and changing business conditions
without requiring a human to click "Run Now" every time.

IMPORTANT:

    scheduler.py decides WHEN work should be initiated.

    runner.py manages HOW a workflow starts or resumes.

    graph.py defines the business workflow.

    executor.py executes individual AI investigation tools.

    employee.py provides employee-specific business logic.

    The ERP remains the authoritative source of business data.


=============================================================================
2. REAL-LIFE ANALOGY - A HUMAN WORKFORCE SUPERVISOR
=============================================================================

Consider a human supervisor responsible for a group
of employees at a large Turf Club.

Every morning, the supervisor checks:

    1. Which employees are scheduled to work today?

    2. Which departments require immediate attention?

    3. Has any important business condition changed?

    4. Are any approvals overdue?

    5. Did anyone leave unfinished work from yesterday?

The supervisor does not personally perform every
employee's business responsibilities.

Instead, the supervisor assigns or initiates work.

For example:

    06:30:
        Ask the Stores Replenisher to review inventory.

    09:05:
        Ask the Collections Officer to review overdue accounts.

    Every 15 minutes:
        Check whether inventory replenishment needs have changed.

    Periodically:
        Review overdue purchasing approvals.

    Every 2 minutes:
        Check whether any completed approval decisions
        still require workflow resumption.

This is conceptually the responsibility of scheduler.py.

It is the operational scheduling coordinator,
not the AI employee performing the business work.


=============================================================================
3. APSCHEDULER - THE SCHEDULING FRAMEWORK
=============================================================================

The module uses APScheduler.

APScheduler is a Python scheduling framework
that supports different ways of triggering jobs.

This implementation uses:

    BackgroundScheduler

    CronTrigger

    IntervalTrigger

BACKGROUND SCHEDULER:

    Runs scheduling activity in the background
    of the hosting Python process.

    This allows the web application or worker process
    to continue performing other responsibilities.

CRON TRIGGER:

    Runs a job according to a calendar schedule.

    Example:

        Every day at 06:30.

INTERVAL TRIGGER:

    Runs a job repeatedly after a configured
    amount of elapsed time.

    Example:

        Every 15 minutes.

IMPORTANT:

    APScheduler triggers jobs.

    It does not itself execute the employee's
    LangGraph business process.

    Scheduled jobs call methods on Engine,
    which handles workflow execution.


=============================================================================
4. THREE DIFFERENT TYPES OF SCHEDULING
=============================================================================

The implementation supports three major
operational concepts.

A. CALENDAR-BASED SCHEDULING

    "Perform this activity at a specified time."

    Example:

        Rex starts its regular inventory review
        every day at 06:30.

B. CHANGE-DETECTION MONITORING

    "Check periodically whether the business
     situation has changed."

    Example:

        Every 15 minutes, check whether the
        inventory replenishment worklist changed.

C. WORKFLOW HOUSEKEEPING

    "Review outstanding operational obligations
     and ensure unfinished work is addressed."

    Examples:

        Escalate overdue approvals.

        Expire approvals after their deadline.

        Resume workflows after a decision
        has already been recorded.

These responsibilities are coordinated
through one WorkforceScheduler class.


=============================================================================
5. MODULE IMPORTS AND DEPENDENCIES
=============================================================================

The module imports:

    logging

        Supports application logging.

    threading

        Provides a Lock used to protect
        scheduler leadership state.

    datetime

        Supports calendar calculations.

    ZoneInfo

        Represents the configured club timezone.

    BackgroundScheduler

        Runs scheduled jobs in the background.

    CronTrigger

        Executes jobs according to cron expressions.

    IntervalTrigger

        Executes jobs at repeated intervals.

    Engine

        Starts and resumes AI employee workflows.

    RunBusy

        Represents an employee run that cannot
        be started because of an operational constraint.


=============================================================================
6. UNDERSTANDING THE SCHEDULER LEADERSHIP PROBLEM
=============================================================================

An enterprise application may run in multiple processes.

For example:

    Process A:
        Workforce Web Application

    Process B:
        Workforce Background Worker

    Process C:
        Another Workforce Application Instance

Each process could create its own scheduler.

Without coordination, all three might attempt
to start Rex at 06:30.

CONCEPTUAL PROBLEM:

    06:30 arrives
          |
          +----------------+----------------+
          |                |                |
          v                v                v
      Process A        Process B        Process C
          |                |                |
          v                v                v
      Start Rex        Start Rex        Start Rex

This could cause:

    - Duplicate AI investigations.
    - Unnecessary Anthropic API usage.
    - Competing work execution.
    - Duplicate business actions.
    - Conflicting operational state.

The solution used here is LEADER ELECTION.

Only the process holding a designated MySQL
named lock is allowed to perform scheduling jobs.


=============================================================================
7. REAL-LIFE ANALOGY - ONE SHIFT SUPERVISOR
=============================================================================

Imagine three experienced supervisors working
in the same Turf Club operations center.

All are capable of assigning work.

However, only one is designated as the
active shift supervisor.

The other two remain available as backups.

If the active supervisor leaves,
another supervisor assumes responsibility.

This prevents all three from issuing
the same work instructions independently.

The scheduler implements a similar approach.

    Process A:
        Active Scheduler Leader

    Process B:
        Standby

    Process C:
        Standby

If Process A loses its MySQL lock connection,
another process can attempt to become leader.

IMPORTANT:

    Leadership determines which process
    initiates scheduled jobs.

    It does not mean that only the leader
    can execute all AI employee workflows.

    Work execution is managed separately
    through the Engine.


=============================================================================
8. THE GLOBAL SCHEDULER LOCK
=============================================================================

The module declares:

    LOCK_NAME = "workforce-scheduler"

This is the MySQL named-lock identifier
used for scheduler leader election.

The leader attempts to acquire the lock using:

    SELECT GET_LOCK(%s, 0) AS ok

With the parameter:

    "workforce-scheduler"

The zero wait time means the process does not
wait for another leader to release the lock.

It attempts immediate acquisition.

If the lock is available:

    The process becomes scheduler leader.

If another process holds the lock:

    The current process remains a standby.

The named lock belongs to the MySQL connection
that acquired it.

The leader maintains a dedicated connection
to retain ownership of the lock.

IMPORTANT:

    This is a cross-process coordination mechanism.

    It is different from Python's threading.Lock,
    which coordinates threads inside one process.


=============================================================================
9. next_cron() - CALCULATE THE NEXT SCHEDULED EXECUTION
=============================================================================

FUNCTION:

    next_cron(expr: str, tz_name: str) -> datetime | None

PURPOSE:

    Calculate the next occurrence of a cron schedule
    in the requested timezone.

The function uses:

    CronTrigger.from_crontab(
        expr,
        timezone=tz
    )

It then calls:

    get_next_fire_time(
        None,
        datetime.now(tz)
    )

EXAMPLE:

    next_cron(
        "30 6 * * *",
        "America/Chicago"
    )

This calculates the next scheduled occurrence
of 06:30 in the America/Chicago timezone.

The exact returned date depends on when
the function is called.

INVALID CRON EXPRESSION:

    If CronTrigger raises ValueError,
    the function returns None.

BUSINESS PURPOSE:

    Provide a way to determine the next
    scheduled execution time.

This can support operational displays
or schedule inspection.

IMPORTANT:

    next_cron() only calculates a time.

    It does not register or execute a job.

    Timezone resolution errors outside
    the caught ValueError are not explicitly
    handled by this function.


=============================================================================
10. WorkforceScheduler - THE OPERATIONAL COORDINATOR
=============================================================================

The module defines:

    class WorkforceScheduler:

This class coordinates recurring jobs and
scheduler leadership.

The constructor receives:

    engine: Engine

It retains:

    self.engine

        Shared Workforce Engine.

    self.cfg

        Workforce configuration.

    self.store

        Operational persistence interface.

    self.leader

        Boolean indicating whether this process
        currently considers itself scheduler leader.

    self._conn

        Dedicated MySQL connection associated
        with leadership.

    self._lock

        Local threading.Lock protecting
        leadership-related state changes.

    self.sched

        APScheduler BackgroundScheduler instance.

Initially:

    leader = False

    _conn = None

    sched = None

The constructor prepares these objects.

It does not start scheduling by itself.


=============================================================================
11. start() - INITIALIZE ALL SCHEDULED JOBS
=============================================================================

FUNCTION:

    WorkforceScheduler.start()

PURPOSE:

    Configure and start the background scheduler.

The function begins by resolving:

    cfg.CLUB_TIMEZONE

into a ZoneInfo timezone.

It then constructs:

    BackgroundScheduler(...)

with the following job defaults:

    coalesce=True

    max_instances=1

    misfire_grace_time=900

These values control job behavior.


12. UNDERSTANDING SCHEDULER JOB DEFAULTS
-----------------------------------------------------------------------------
COALESCE:

    coalesce=True

    When multiple scheduled executions have been missed,
    APScheduler can combine them into one execution
    instead of attempting every missed occurrence.

REAL-LIFE ANALOGY:

    A supervisor returns after a short outage.

    Rather than instructing Rex to perform every
    missed inventory check separately, the scheduler
    can perform one consolidated check.


MAX_INSTANCES:

    max_instances=1

    APScheduler limits each registered job
    to one concurrent executing instance
    within that scheduler.

BUSINESS EXAMPLE:

    The watch job is still running when
    its next scheduled interval arrives.

    APScheduler does not start another
    concurrent instance of that same job
    in the same scheduler.

IMPORTANT:

    This does not limit all employee runs
    across multiple Engine processes.

    It applies to APScheduler job instances.


MISFIRE GRACE TIME:

    misfire_grace_time=900

    A missed scheduled execution may still
    be eligible to run within 900 seconds,
    or 15 minutes, of its expected time.

    Older missed occurrences are not necessarily
    executed.

The exact handling of missed executions
is governed by APScheduler.


=============================================================================
13. EMPLOYEE CRON JOB REGISTRATION
=============================================================================

During start(), the scheduler iterates through:

    self.engine.roster.values()

Every registered Employee receives
a cron job definition.

The scheduler obtains the expression using:

    e.cron(self.cfg)

The job is registered using:

    CronTrigger.from_crontab(...)

The job calls:

    self.scheduled_run

with the employee code as an argument.

JOB IDENTIFIER:

    cron-<employee_code>

EXAMPLE FOR REX:

    Employee code:
        replenisher

    Job ID:
        cron-replenisher

    Employee title:
        AI Stores Replenisher

    Job name:
        AI Stores Replenisher - schedule

BUSINESS EXAMPLE:

    Default cron:

        30 6 * * *

    Meaning:

        Run every day at 06:30,
        in the configured club timezone.

IMPORTANT:

    The scheduler registers cron jobs
    from the Employee roster.

    Therefore, different AI employees
    can have different working schedules.

    The current code registers a cron job
    for every employee in the roster.

    Employee enablement is checked later
    when a scheduled run is triggered.


=============================================================================
14. EMPLOYEE WATCH JOB REGISTRATION
=============================================================================

The scheduler also checks:

    minutes = e.watch_interval(self.cfg)

If the interval is truthy,
an IntervalTrigger job is registered.

JOB IDENTIFIER:

    watch-<employee_code>

EXAMPLE FOR REX:

    watch-replenisher

ILLUSTRATIVE INTERVAL:

    15 minutes

Unlike a cron job, which follows specific
calendar times, the watch job runs repeatedly.

BUSINESS PURPOSE:

    Detect relevant changes in ERP business conditions.

For Rex:

    Detect changes in the inventory replenishment worklist.

For another employee:

    Detect changes in that employee's own
    business worklist.

IMPORTANT:

    The watch interval is employee-specific.

    The generic scheduler does not need
    to understand the business details
    of each employee.


=============================================================================
15. ENGINE HOUSEKEEPING JOBS
=============================================================================

In addition to employee jobs,
the scheduler registers three shared jobs.

A. APPROVAL ESCALATION AND EXPIRY

    Job ID:
        escalation

    Interval:
        cfg.ESCALATION_CHECK_MINUTES

    Purpose:
        Review overdue pending approvals.


B. RECOVERY SWEEPER

    Job ID:
        sweeper

    Interval:
        Every 2 minutes.

    Purpose:
        Resume runs with decisions recorded
        but not yet processed.


C. LEADER ELECTION

    Job ID:
        leader

    Interval:
        Every 30 seconds.

    Purpose:
        Maintain or acquire scheduler leadership.

After registering the jobs, start() calls:

    self.sched.start()

and immediately invokes:

    self.elect()

The immediate election attempt avoids waiting
for the first 30-second election interval.


=============================================================================
16. elect() - CHOOSE THE ACTIVE SCHEDULER PROCESS
=============================================================================

FUNCTION:

    WorkforceScheduler.elect()

PURPOSE:

    Maintain or acquire scheduler leadership.

The function uses:

    with self._lock:

This protects leadership-related operations
against concurrent access by threads in
the same Python process.

LEADERSHIP SEQUENCE:

    STEP 1:

        If an existing leader connection is present,
        ping it without automatic reconnection.

    STEP 2:

        If the connection is still valid,
        return without attempting another lock.

    STEP 3:

        If the connection has failed,
        clear the stored connection and
        local leadership flag.

    STEP 4:

        Open a new MySQL connection.

    STEP 5:

        Attempt to acquire:

            workforce-scheduler

    STEP 6:

        If successful:
            Save the connection.
            Set leader=True.

    STEP 7:

        If unsuccessful:
            Close the attempted connection.

IMPORTANT:

    The method does not perform a voting process
    among application instances.

    Leadership is determined by exclusive
    ownership of the MySQL named lock.

    The MySQL server acts as the coordination
    authority for this mechanism.


=============================================================================
17. REAL-LIFE ANALOGY - LEADER ELECTION AND A PHYSICAL KEY
=============================================================================

Imagine an operations office with one physical key
to the master scheduling cabinet.

Several supervisors may be qualified
to manage the daily schedules.

However, only the person holding the key
is permitted to issue the scheduling instructions.

When the key is returned, another supervisor
can take responsibility.

The MySQL named lock functions conceptually
like that exclusive key.

    GET_LOCK():
        Attempt to obtain the key.

    Successful acquisition:
        Become active supervisor.

    Lock already held:
        Remain on standby.

    Connection closes:
        Release the key.

This is a common distributed-systems principle:

    Only one active coordinator should perform
    a particular shared responsibility at a time.


=============================================================================
18. scheduled_run() - START WORK AT A SCHEDULED TIME
=============================================================================

FUNCTION:

    scheduled_run(code: str) -> None

PURPOSE:

    Start an AI employee when its cron job fires.

The method first checks:

    self.leader

and:

    self.store.is_enabled(code)

If either condition is false,
the method returns without starting a run.

If both conditions pass, it invokes:

    self.engine.start(
        code,
        "SCHEDULE",
        "schedule"
    )

EXAMPLE:

    At 06:30, the cron job for Rex fires.

    Employee code:
        replenisher

    The scheduler calls:

        engine.start(
            "replenisher",
            "SCHEDULE",
            "schedule"
        )

The Engine creates and submits a run.

IMPORTANT:

    If RunBusy is raised, the scheduler
    logs that the scheduled execution
    was skipped.

    This method does not automatically
    retry the skipped run.

    Other unexpected exceptions are not
    caught by this specific method.


=============================================================================
19. watch() - DETECT BUSINESS CHANGES WITHOUT CALLING AN LLM
=============================================================================

FUNCTION:

    watch(code: str) -> None

PURPOSE:

    Check whether an employee's business
    worklist has changed enough to justify
    starting a new AI workflow.

This is one of the most useful capabilities
in the scheduler.

The watch process does not invoke Claude
merely to ask whether something changed.

Instead, it executes the employee's
deterministic prepare() callback.

For Rex:

    prepare() retrieves inventory shortages,
    existing requisitions, purchase orders,
    pending approvals, and computes the
    uncovered replenishment worklist.

The result is a Facts object.

This avoids paying for an LLM investigation
when the business worklist has not changed.


=============================================================================
20. THE WATCH PROCESS - STEP BY STEP
=============================================================================

STEP 1 - CHECK SCHEDULER LEADERSHIP

    If this process is not the leader,
    the watch returns.

STEP 2 - CHECK EMPLOYEE ENABLEMENT

    If the employee is disabled,
    the watch returns.

STEP 3 - CHECK FOR AN ACTIVE RUN

    If an active run already exists,
    the watch returns.

STEP 4 - RESOLVE THE EMPLOYEE

    e = self.engine.roster[code]

STEP 5 - PREPARE CURRENT BUSINESS FACTS

    facts = e.prepare(
        self.engine.tool_context(e, None)
    )

    This may perform authenticated ERP reads.

    The ToolContext is created without
    an associated run ID.

STEP 6 - HANDLE ERP FAILURES

    If preparation raises an exception,
    the scheduler logs a warning and returns.

    An ERP outage therefore does not
    terminate the scheduler through
    this watch operation.

STEP 7 - CHECK FOR AN EMPTY WORKLIST

    If facts.empty is true:

        Save the current fingerprint.

        Do not start an AI run.

STEP 8 - COMPARE WORKLIST FINGERPRINTS

    If the new fingerprint is nonempty
    and equals the stored fingerprint:

        Do not start an AI run.

STEP 9 - START A RUN WHEN APPROPRIATE

    If actionable facts remain and the
    fingerprint does not match:

        engine.start(
            code,
            "WATCH",
            "watch",
            facts
        )

STEP 10 - LOG THE RESULT

    The scheduler records that the
    watch-triggered run was submitted.

IMPORTANT:

    The already-computed Facts object
    is supplied to Engine.start().

    This allows the graph's prepare node
    to reuse those facts rather than
    necessarily querying the ERP again.


=============================================================================
21. REAL-LIFE ANALOGY - SECURITY PATROL AND CHANGE DETECTION
=============================================================================

Imagine a security officer who patrols
a warehouse every 15 minutes.

The officer does not request a full
management investigation after every patrol.

Instead, the officer compares the current
situation with the previous observation.

FIRST PATROL:

    All storage areas normal.

    No action required.

SECOND PATROL:

    All storage areas remain normal.

    No action required.

THIRD PATROL:

    An important condition has changed.

    The officer initiates the appropriate
    response procedure.

This is similar to the watch mechanism.

The scheduler performs lightweight,
deterministic inspections.

The AI employee's full investigation
begins only when the worklist indicates
a new actionable condition.


=============================================================================
22. WHAT IS A FINGERPRINT?
=============================================================================

A fingerprint is a compact representation
of an employee's current business worklist.

For Rex, employee.py calculates a fingerprint
from the actionable inventory items and
their net replenishment quantities.

Conceptually:

    Worklist:

        Horse Feed: 40 bags
        Bottled Water: 25 cases

    Fingerprint:

        A hash representing the worklist state.

If the worklist changes:

        Horse Feed: 60 bags
        Bottled Water: 25 cases

the calculated fingerprint changes.

The scheduler compares:

    facts.fingerprint

against:

    self.store.fingerprint(code)

If they are equal and the fingerprint
is nonempty, no new run is started.

BUSINESS PURPOSE:

    Avoid repeatedly asking Claude to investigate
    the same unchanged business situation.

IMPORTANT:

    A fingerprint is not a complete ERP snapshot.

    It represents only the business fields
    selected by the employee's fingerprint logic.

    For Rex, a change in unrelated ERP information
    may not alter the fingerprint.

    A missing or empty fingerprint does not
    satisfy the equality-based skip condition
    for a nonempty worklist.


=============================================================================
23. WATCH POLLING VS. EVENT-DRIVEN ARCHITECTURE
=============================================================================

There are two common ways to detect
enterprise business changes.

APPROACH A - EVENT-DRIVEN NOTIFICATION

    ERP changes
        |
        v
    ERP publishes event
        |
        v
    Message broker
        |
        v
    AI Workforce reacts

Examples of supporting technologies include:

    Kafka
    RabbitMQ
    Cloud Pub/Sub

This requires the ERP to publish
the relevant event.


APPROACH B - POLLING

    Workforce Scheduler
        |
        v
    Periodic ERP GET calls
        |
        v
    Prepare current facts
        |
        v
    Compare fingerprint
        |
        v
    Start run if changed

This is the approach implemented here.

ADVANTAGE:

    No new ERP event-publishing mechanism
    is required.

TRADEOFF:

    Changes are detected only when
    the polling job runs.

    Polling also generates recurring
    ERP read traffic.

    The observed change may be discovered
    later than it actually occurred.

    Worklist fingerprinting provides a
    practical form of change detection,
    not a guarantee of capturing every
    intermediate ERP state.


=============================================================================
24. REAL-LIFE EXAMPLE - REX DETECTS AN INVENTORY CHANGE
=============================================================================

Assume Rex's watch interval is 15 minutes.

09:00:

    Inventory shortage worklist:

        Horse Feed: 40 bags

    Stored fingerprint represents:

        Horse Feed: 40

    Result:
        No new run.


09:15:

    Inventory shortage worklist:

        Horse Feed: 40 bags

    Fingerprint unchanged.

    Result:
        No new run.


09:30:

    New inventory consumption occurs.

    The ERP calculates:

        Horse Feed: 55 bags required

    Fingerprint changes.

    Result:
        The watch requests a Rex run.


09:30 - WORKFORCE ENGINE:

    Starts a new LangGraph run.

    Claude investigates the current business context.

    Deterministic planning validates the proposal.

    The resulting action may execute automatically
    or require Procurement buyer approval.

IMPORTANT:

    The watch detects the changed worklist.

    It does not itself calculate AI proposals
    or submit purchase requisitions.


=============================================================================
25. escalate() - CHECK OVERDUE APPROVALS
=============================================================================

FUNCTION:

    WorkforceScheduler.escalate()

PURPOSE:

    Invoke the shared approval escalation
    and expiry process.

The method first verifies:

    self.leader

If this process is not the scheduler leader,
it returns.

Otherwise, it calls:

    escalate_and_expire(self.engine)

This separates the scheduled job entry point
from the actual escalation processing function.


=============================================================================
26. escalate_and_expire() - MANAGE APPROVAL DEADLINES
=============================================================================

FUNCTION:

    escalate_and_expire(
        engine: Engine
    ) -> tuple[int, int]

PURPOSE:

    Identify overdue human approvals,
    record escalations, expire unanswered
    requests, and resume affected workflows.

RETURN TYPE:

    tuple[int, int]

The returned values represent:

    First integer:
        Number of approvals newly escalated.

    Second integer:
        Number of approvals newly expired.

EXAMPLE:

    (3, 1)

Meaning:

    Three approvals were escalated.

    One approval expired.


=============================================================================
27. APPROVAL ESCALATION PROCESS
=============================================================================

The function retrieves:

    store.due_for_escalation()

Each returned approval is evaluated using:

    store.mark_escalated(ap["id"])

If the Store confirms a new escalation:

    1. Increment the escalated count.

    2. Resolve the corresponding Employee.

    3. Record an ESCALATED activity.

    4. Record an escalation step in the run history.

The activity identifies:

    - Employee code.
    - Run ID.
    - Approval ID.
    - Proposed action title.
    - Required approver context.
    - Escalation destination.

The configured escalation target in
the current message is:

    TC_ADMIN

IMPORTANT:

    This function records an escalation.

    The shown implementation does not
    directly send an email or notification
    to TC_ADMIN.

    Any notification delivery would require
    functionality elsewhere in the system.


=============================================================================
28. REAL-LIFE ANALOGY - MANAGEMENT ESCALATION
=============================================================================

Imagine a purchasing request submitted
to the Procurement Buyer.

The request must be reviewed promptly.

At 09:00:

    Approval request created.

At 13:00:

    Four hours have elapsed.

    The buyer has not made a decision.

The business process escalates the
overdue approval to administration.

This resembles a human manager asking:

    "Why is this request still pending?
     Does someone else need to intervene?"

The AI Workforce does not need to ask Claude
to determine whether the deadline has passed.

The escalation decision is based on
configured time thresholds and Store data.

This is deterministic operational governance.


=============================================================================
29. APPROVAL EXPIRATION PROCESS
=============================================================================

After handling escalations, the function retrieves:

    store.due_for_expiry()

For each eligible approval, it calls:

    store.expire(ap["id"])

If expiration succeeds:

    1. Increment the expired count.

    2. Record an EXPIRED activity.

    3. Mark the approval as expired
       through the Store operation.

    4. Request resumption of the
       corresponding LangGraph run.

The resumption call is:

    engine.resume(
        ap["run_id"],
        "expired"
    )

WHY RESUME AN EXPIRED APPROVAL?

Because the paused LangGraph still needs
to process the final decision outcome.

In graph.py:

    apply_decisions()

recognizes approvals that are no longer pending.

An expired approval is recorded as
an action that must not be executed.

The workflow can then proceed toward
its final report.

IMPORTANT:

    Expiration does not mean approval.

    An expired action must not be
    automatically executed merely because
    the waiting period has ended.


=============================================================================
30. REAL-LIFE ANALOGY - AN EXPIRED PURCHASE REQUEST
=============================================================================

Imagine that a buyer receives a request
to purchase supplies for an event.

The event is scheduled for the following week.

The buyer does not respond before
the approval deadline.

The request becomes stale.

Rather than leaving it pending forever,
the organization marks it expired.

The business process records:

    Request expired.

    No authorized purchase was made.

    Workflow outcome must be finalized.

The AI Workforce follows the same principle.

The scheduler detects expiration.

The Store records the expiration.

The Engine resumes the paused graph.

The graph records that the business
action was not carried out.


=============================================================================
31. sweep() - RECOVER DECIDED BUT UNPROCESSED WORK
=============================================================================

FUNCTION:

    WorkforceScheduler.sweep()

PURPOSE:

    Find runs whose approval decisions
    have already been recorded but whose
    workflows have not yet resumed.

The method first checks:

    self.leader

Only the scheduler leader performs the sweep.

The method retrieves:

    self.store.runs_needing_resume()

It then iterates through the returned run IDs.

For each run:

    engine.resume(
        run_id,
        "sweeper"
    )

The sweeper is registered to run
every two minutes.


=============================================================================
32. REAL-LIFE ANALOGY - SHIFT HANDOVER
=============================================================================

Consider an office where a manager
approves a purchase request.

The approval has been recorded.

However, the employee responsible
for processing the request leaves
before completing the next step.

The following shift reviews
unfinished approved requests.

It discovers:

    Approval completed.

    Business processing still pending.

The new shift resumes the work.

This is conceptually what the
Workforce sweeper does.

It bridges the gap between:

    "A human decision was recorded"

and:

    "The paused workflow resumed
     and processed that decision."


=============================================================================
33. WHY THE SWEEPER MATTERS IN A WEB APPLICATION
=============================================================================

Consider this operational sequence.

STEP 1:

    Rex requests buyer approval.

STEP 2:

    LangGraph pauses at await_approval.

STEP 3:

    The buyer approves through the web interface.

STEP 4:

    The approval decision is saved.

STEP 5:

    The web process stops before the
    resume request can complete.

WITHOUT A SWEEPER:

    The approval may remain recorded,
    but downstream execution may not continue.

WITH A SWEEPER:

    The scheduler periodically asks Store
    which runs need resumption.

    The affected run is submitted to Engine.resume().

    The Engine reconstructs the graph
    using the saved MySQL checkpoint.

    graph.py continues through apply_decisions().

BUSINESS BENEFIT:

    A recorded approval is less likely
    to remain unprocessed indefinitely
    because of a temporary process failure.

IMPORTANT:

    The sweeper is a recovery mechanism.

    It is not a guarantee that an external
    ERP transaction will eventually succeed.

    Recovery still depends on MySQL,
    the Engine, and the graph being operational.


=============================================================================
34. jobs() - INSPECT REGISTERED SCHEDULER JOBS
=============================================================================

FUNCTION:

    WorkforceScheduler.jobs() -> list[dict]

PURPOSE:

    Return a summary of registered APScheduler jobs.

If the scheduler has not been initialized:

    return []

Otherwise, the function returns a list
of dictionaries containing:

    id:
        APScheduler job identifier.

    name:
        Human-readable job name.

    next:
        Next scheduled execution datetime.

EXAMPLE OUTPUT:

    [
        {
            "id": "cron-replenisher",
            "name": "AI Stores Replenisher - schedule",
            "next": <datetime value>
        },
        {
            "id": "watch-replenisher",
            "name": "AI Stores Replenisher - watch",
            "next": <datetime value>
        }
    ]

The actual next-run timestamps depend
on the scheduler's current state.

BUSINESS PURPOSE:

    Support operational inspection
    of configured Workforce jobs.

IMPORTANT:

    This method returns scheduler metadata.

    It does not start, stop, or modify jobs.


=============================================================================
35. shutdown() - STOP THE LOCAL SCHEDULER
=============================================================================

FUNCTION:

    WorkforceScheduler.shutdown()

PURPOSE:

    Stop the local background scheduler
    and release the leadership connection.

PROCESSING STEPS:

    1. If APScheduler exists,
       request scheduler shutdown.

    2. Acquire the local threading lock.

    3. Close the retained MySQL connection,
       if one exists.

    4. Clear the connection reference.

    5. Set leader=False.

The APScheduler shutdown uses:

    wait=False

Therefore, the shutdown call does not
wait for every currently executing
scheduler job to finish.

Closing the MySQL connection releases
the named lock held by that connection.

IMPORTANT:

    This method manages the scheduler.

    It does not call Engine.shutdown()
    and does not independently stop all
    background LangGraph executions.


=============================================================================
36. THE COMPLETE SCHEDULER LIFECYCLE
=============================================================================

When an application process starts:

    Application Startup
           |
           v
    Create Engine
           |
           v
    Create WorkforceScheduler
           |
           v
    WorkforceScheduler.start()
           |
           v
    Register Employee Cron Jobs
           |
           v
    Register Employee Watch Jobs
           |
           v
    Register Escalation Job
           |
           v
    Register Sweeper Job
           |
           v
    Register Election Job
           |
           v
    Start APScheduler
           |
           v
    Attempt MySQL Leader Election
           |
       +---+---+
       |       |
       v       v
    Leader   Standby
       |       |
       v       v
    Execute   Periodically
    Due Jobs  Retry Election
       |
       v
    Engine.start() / Engine.resume()
       |
       v
    LangGraph Business Workflow

When the process shuts down:

    Stop Scheduler
           |
           v
    Close Leadership Connection
           |
           v
    Release MySQL Named Lock
           |
           v
    Another Process May Become Leader


=============================================================================
37. HOW SCHEDULER FAILOVER WORKS
=============================================================================

Assume two application processes are running.

PROCESS A:

    Workforce web process.

PROCESS B:

    Workforce worker process.

Both initialize WorkforceScheduler.

Initially:

    Process A acquires:

        workforce-scheduler

    Process A becomes leader.

    Process B cannot acquire the lock.

    Process B remains standby.

Now assume Process A crashes.

Its MySQL connection eventually closes
or is detected as lost.

The named lock becomes available.

During a subsequent election attempt:

    Process B requests the lock.

    If successful:

        Process B becomes leader.

    Process B can now initiate scheduled jobs.

IMPORTANT:

    Election attempts are scheduled every
    30 seconds.

    This does not guarantee takeover
    within exactly 30 seconds.

    Actual failover depends on factors such as:

        - Database connection failure detection.
        - Scheduler execution availability.
        - MySQL responsiveness.
        - APScheduler job timing.

The 30-second interval is the configured
election cadence, not a hard recovery guarantee.


=============================================================================
38. DIFFERENCE BETWEEN TWO MYSQL LOCKS
=============================================================================

The Workforce architecture uses two
distinct named-lock mechanisms.

SCHEDULER LEADERSHIP LOCK:

    Name:

        workforce-scheduler

    Defined in:

        scheduler.py

    Purpose:

        Elect one process to initiate
        scheduled Workforce jobs.

RUN EXECUTION LOCK:

    Name format:

        workforce-run-<run_id>

    Defined in:

        runner.py

    Purpose:

        Prevent multiple processes from
        advancing the same LangGraph run
        at the same time.

EXAMPLE:

    Scheduler lock:

        workforce-scheduler

    Run lock:

        workforce-run-125

ARCHITECTURAL DISTINCTION:

    Scheduler lock:
        Who coordinates scheduled work?

    Run lock:
        Who may advance this particular run now?

These locks address different concurrency problems.

They do not replace the need for ERP transaction
idempotency and database consistency controls.


=============================================================================
39. WHY THE SCHEDULER DOES NOT NEED TO UNDERSTAND EACH BUSINESS DOMAIN
=============================================================================

The scheduler uses generic employee interfaces.

Examples:

    e.cron(self.cfg)

    e.watch_interval(self.cfg)

    e.prepare(...)

    e.code

    e.title

It does not need to know:

    - How inventory reorder points work.

    - How a collections balance is calculated.

    - How a racing meeting affects demand.

    - How a procurement price tolerance is enforced.

Those responsibilities belong to
the employee-specific implementation.

For Rex:

    prepare() calculates inventory replenishment facts.

For another AI employee:

    prepare() may calculate a completely different
    business worklist.

This allows one scheduler to coordinate
many different enterprise AI employees.

ARCHITECTURAL PRINCIPLE:

    Separate generic orchestration from
    employee-specific business logic.


=============================================================================
40. END-TO-END EXAMPLE - REX WORKS THROUGHOUT THE DAY
=============================================================================

Assume the following illustrative configuration:

    AI Employee:
        Rex

    Scheduled Run:
        Every day at 06:30.

    Watch Interval:
        Every 15 minutes.

    Buyer Escalation:
        After 240 minutes.

    Buyer Expiration:
        After 72 hours.

    Sweeper:
        Every 2 minutes.

    Leader Election:
        Every 30 seconds.


06:30 - SCHEDULED EXECUTION

    APScheduler triggers:

        scheduled_run("replenisher")

    The leader starts Rex.

    runner.py creates a LangGraph run.

    graph.py executes the replenishment workflow.


07:00 - BUSINESS PROCESSING

    Rex's tools investigate inventory,
    procurement, racing, and hospitality.

    Claude produces a structured proposal.

    Deterministic Python policy determines
    whether approval is required.


07:15 - WORKLIST WATCH

    The scheduled watch checks current
    inventory replenishment facts.

    If the worklist is unchanged,
    no new AI run is started.


09:00 - NEW INVENTORY SHORTAGE

    Inventory consumption changes
    the ERP replenishment worklist.


NEXT WATCH POLL

    The watch recalculates Facts.

    The fingerprint differs from the
    previously stored fingerprint.

    A new Rex run is requested,
    provided no active run blocks it.


LATER - BUYER APPROVAL REQUIRED

    Rex proposes a requisition above
    the automatic execution threshold.

    graph.py creates an approval request.

    LangGraph pauses at await_approval.


AFTER ESCALATION THRESHOLD

    The escalation job detects
    the overdue approval.

    The Store records escalation to TC_ADMIN.


IF THE BUYER APPROVES

    The approval decision is recorded.

    The Engine attempts to resume the run.

    If that resumption is interrupted,
    the sweeper can identify the run
    for another resume attempt.


IF THE APPROVAL EXPIRES

    The expiration process updates
    the approval record.

    The Engine resumes the run.

    The graph records that the action
    must not be carried out.


FINAL OUTCOME

    graph.py reports the completed,
    skipped, rejected, expired, or
    failed business actions.

IMPORTANT:

    This example illustrates the interaction
    of the scheduler and other components.

    Actual execution times and business
    outcomes depend on configuration,
    trigger timing, and live ERP conditions.


=============================================================================
41. SCHEDULER JOB RESPONSIBILITY MATRIX
=============================================================================

Job / Method              Responsibility
-----------------------------------------------------------------------------
next_cron()               Calculate the next occurrence
                          of a cron expression.

WorkforceScheduler        Coordinate scheduling and
                          scheduler leadership.

start()                   Register jobs and start
                          APScheduler.

elect()                   Acquire or maintain the
                          scheduler leadership lock.

scheduled_run()           Start an employee according
                          to its cron schedule.

watch()                   Poll ERP facts and start
                          a run when the actionable
                          worklist changes.

escalate()                Trigger overdue approval
                          processing.

escalate_and_expire()     Record escalations, expire
                          approvals, and request
                          workflow resumption.

sweep()                   Resume runs with previously
                          recorded decisions.

jobs()                    Return scheduler job metadata.

shutdown()                Stop the scheduler and
                          release leadership resources.


=============================================================================
42. IMPORTANT DESIGN CHARACTERISTICS AND LIMITATIONS
=============================================================================

A. ONE ACTIVE SCHEDULER LEADER

    The design uses a shared MySQL named lock
    to coordinate scheduled work.

B. PER-PROCESS SCHEDULERS

    Each process may have its own
    BackgroundScheduler instance.

C. LEADER-GATED BUSINESS JOBS

    Cron, watch, escalation, and sweep
    return immediately when the process
    does not consider itself leader.

D. DATABASE DEPENDENCY

    Leader election requires an available
    MySQL database connection.

E. WATCH POLLING

    ERP change detection uses scheduled
    polling rather than published ERP events.

F. NO DIRECT LLM CALL IN WATCH

    The watch executes deterministic
    business preparation only.

    If it starts a run, that downstream
    run may invoke Claude.

G. FINGERPRINT-BASED DEDUPLICATION

    Unchanged nonempty fingerprints
    suppress repeated watch-triggered runs.

H. ACTIVE RUN PROTECTION

    The watch checks for active runs
    before starting another.

I. SCHEDULER JOB COALESCING

    Missed scheduling occurrences may
    be combined according to APScheduler
    job defaults.

J. LOCAL JOB INSTANCE LIMIT

    max_instances=1 applies within
    the APScheduler instance.

K. NO DIRECT APPROVAL AUTHORIZATION

    The scheduler does not authenticate
    human approvers or verify their roles.

L. ESCALATION RECORDING

    Escalation creates activity and
    run-history records.

    The shown code does not directly
    dispatch escalation notifications.

M. APPROVAL EXPIRATION

    Expired approvals trigger
    workflow resumption.

N. RECOVERY SWEEPER

    The sweeper periodically searches
    for runs requiring resumption.

O. NO DURABLE APSCHEDULER JOB STORE SHOWN

    The scheduler registers its jobs
    during process startup.

    The shown code does not configure
    a persistent APScheduler job store.

P. NO GUARANTEED EXACTLY-ONCE EXECUTION

    Leader election reduces duplicate
    scheduling but does not independently
    guarantee exactly-once ERP writes.

Q. LEADERSHIP FLAG IS LOCAL STATE

    self.leader reflects the process's
    last known leadership state.

    It is not revalidated against MySQL
    inside every business job.

R. FAILED ELECTION ATTEMPTS

    elect() logs unexpected failures.

    Election attempts continue when
    the periodic election job runs.

S. SHUTDOWN BEHAVIOR

    shutdown(wait=False) does not wait
    for all running scheduler jobs.

T. STARTUP CONFIGURATION

    Invalid cron expressions or unavailable
    configuration dependencies may cause
    scheduler startup to fail.

U. NO PER-JOB DISTRIBUTED LOCK

    The code uses one global leadership lock
    rather than separate distributed locks
    for every scheduled job.

V. FAILOVER IS NOT INSTANTANEOUS

    Election runs every 30 seconds,
    subject to connection and scheduling behavior.


=============================================================================
43. RELATIONSHIP TO THE OTHER WORKFORCE MODULES
=============================================================================

scheduler.py:

    Decides WHEN an AI employee should work.

runner.py:

    Creates, invokes, and resumes LangGraph runs.

graph.py:

    Defines HOW business activities progress
    through nodes, edges, and decisions.

executor.py:

    Validates and executes registered
    read-tool requests.

employees/<employee>/tools.py:

    Defines the business information
    an AI employee can investigate.

employees/<employee>/employee.py:

    Defines business preparation,
    deterministic planning,
    approval editing, and ERP execution.

store.py:

    Manages operational run records,
    approvals, status, and history.

platform:

    Supplies authenticated ERP access
    and other shared infrastructure.

MySQL:

    Supports operational persistence,
    LangGraph checkpoints, and
    named-lock coordination.

APScheduler:

    Triggers scheduled and recurring jobs.

Anthropic Claude:

    Provides business reasoning inside
    the employee's LangGraph workflow.

The scheduler coordinates all these
components without implementing
their business responsibilities.


=============================================================================
44. THE DIFFERENCE BETWEEN A SCHEDULER AND AN AI AGENT
=============================================================================

This distinction is important when explaining
enterprise agentic systems.

THE SCHEDULER:

    Uses deterministic time and state rules.

    It decides when an employee should run.

    It does not use an LLM to determine
    whether a cron job is due.

THE AI EMPLOYEE:

    Uses registered business tools,
    business facts, and AI reasoning.

    It investigates a business problem.

THE GRAPH:

    Coordinates the employee's investigation,
    policy evaluation, approval, and execution.

THE ERP:

    Remains the authoritative business system.

REAL-LIFE ANALOGY:

    The scheduler is the supervisor
    assigning work.

    The AI employee is the specialist
    performing the investigation.

    The graph is the operating procedure
    governing the work.

    The ERP is the organization's
    authoritative record-keeping system.

This separation is valuable because
enterprise scheduling does not require
LLM reasoning.

Deterministic scheduling is generally
more predictable and easier to govern.


=============================================================================
45. FINAL FUNCTIONAL AND ARCHITECTURAL SUMMARY
=============================================================================

scheduler.py provides the time-driven
operational infrastructure for the
Enterprise AI Workforce.

It supports:

    1. Employee-specific cron schedules.

    2. Employee-specific ERP watch intervals.

    3. Deterministic change detection
       using prepared Facts and fingerprints.

    4. Automatic initiation of eligible
       AI employee runs.

    5. Approval escalation monitoring.

    6. Expiration of overdue approvals.

    7. Resumption of expired approval workflows.

    8. Recovery of decided but unprocessed
       approval workflows.

    9. Cross-process scheduler leader election.

   10. Graceful leadership resource cleanup.

BUSINESS BENEFIT:

    AI employees can operate on schedules
    and respond to changing ERP conditions
    without continuous manual triggering.

    Approval requests can be monitored
    and escalated using defined business rules.

    Previously recorded approval decisions
    can be recovered after operational
    interruptions.

TECHNICAL BENEFIT:

    The scheduler separates time-based
    and change-driven orchestration from
    AI reasoning and business execution.

    MySQL named locks coordinate
    scheduling across multiple processes.

    APScheduler manages recurring jobs.

    The Workforce Engine manages
    LangGraph workflow execution.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    A production-oriented AI workforce
    must operate as a managed business
    system rather than as a collection
    of isolated LLM conversations.

    It needs:

        - Predictable work schedules.
        - Business change detection.
        - Operational concurrency controls.
        - Human approval deadlines.
        - Failure recovery mechanisms.
        - Durable workflow state.
        - Clear separation of responsibilities.

THE CENTRAL ARCHITECTURAL IDEA:

    APScheduler determines WHEN jobs are due.

    MySQL leadership determines WHICH process
    coordinates scheduled execution.

    The Engine determines HOW a run is started
    or resumed.

    LangGraph determines WHICH workflow stage
    executes next.

    Claude determines WHICH business information
    to investigate and WHAT to recommend.

    Deterministic Python policies determine
    WHAT actions are permitted.

    Human approvers retain authority
    over actions requiring approval.

    The ERP remains the system of record.

=============================================================================
"""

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
            with buffer_scope() as calls, step(phase="watch"):      # kept and stored on the run it starts, if any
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
            if getattr(self.engine, "wire_ready", False):           # the ERP reads that produced this run's worklist
                for call in calls:
                    try:
                        self.store.http_exchange(run_id, code, call, self.cfg.CAPTURE_MAX_BYTES)
                    except Exception:  # noqa: BLE001 - capture never stops the scheduler
                        log.exception("Could not store a captured watch call of run %s", run_id)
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
