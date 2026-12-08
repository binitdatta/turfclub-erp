"""The graph every AI employee runs on (one LangGraph thread per run, checkpointed in MySQL):

    START -> prepare --(nothing to do)--------------------------------------------------------> report -> END
                |
                v
              agent <-> tools          Claude investigates with the employee's READ tools, then calls submit_proposal
                |  (no tool call: one nudge, then plan without a proposal)
                v
              plan                     deterministic policy: AUTO / APPROVAL / SKIP for every proposed action
                v
              execute_auto             AUTO actions -> the ERP, as the employee's service account
                v
              request_approvals --(none)-------------------------------------------------------> report
                v
              await_approval  <-----+  interrupt(): the thread is saved in MySQL and the run is paused - minutes or
                v                   |  days - until a person decides in the inbox (or the approval expires)
              apply_decisions ------+  approved -> ERP (with the approver's edits); rejected / expired -> recorded
                v   (all decided)
              report -> END

The model only ever sees read tools plus submit_proposal. Nothing it says reaches the ERP except through plan() (code)
and execute() (code), and anything the policy reserves for a person waits at await_approval.
"""
from __future__ import annotations


"""
=============================================================================
FUNCTIONAL AND ARCHITECTURAL DOCUMENTATION
Module: workforce/engine/graph.py
Component: Enterprise AI Workforce - LangGraph Workflow
Purpose: Define How Enterprise AI Employees Think, Investigate,
         Make Proposals, Request Approval, and Execute Business Actions
=============================================================================

1. THE BIG PICTURE - WHAT IS THIS FILE RESPONSIBLE FOR?
-----------------------------------------------------------------------------
Imagine that Rollingstone Turf Club employs several AI employees.

Rex monitors inventory and prepares purchase requisitions.

Other AI employees may eventually work in Finance, Membership,
Hospitality, Racing, Human Resources, or other business departments.

Although their business responsibilities are different, they all
need to follow a controlled process:

    1. Understand the business problem.

    2. Gather relevant business information.

    3. Investigate the problem using approved tools.

    4. Prepare a proposed course of action.

    5. Apply enterprise business policies.

    6. Execute actions that are permitted automatically.

    7. Request human approval when necessary.

    8. Record the final outcome.

This file defines that common workflow.

Rather than writing a large sequence of tightly coupled Python
instructions, the application represents the workflow as a GRAPH.

A graph makes it possible to:

    - Move between different processing stages.
    - Choose different paths based on business conditions.
    - Repeat activities when more investigation is needed.
    - Pause while waiting for a human decision.
    - Resume processing from a saved checkpoint.
    - Finish without unnecessary work.

LangGraph provides the framework for implementing this behavior.

IMPORTANT:

    graph.py defines the structure and business processing stages.

    runner.py creates the runtime context, compiles the graph,
    invokes it, and coordinates MySQL checkpoint persistence.

    executor.py performs individual registered read-tool calls.

    Each employee's employee.py supplies its own business
    preparation, planning, and execution functions.


=============================================================================
2. UNDERSTANDING GRAPH THEORY THROUGH REAL-LIFE EXAMPLES
=============================================================================

Graph Theory is a branch of mathematics concerned with relationships
and connections between objects.

A graph consists primarily of:

    NODES:
        Objects, places, activities, or processing steps.

    EDGES:
        Connections between those nodes.

Consider a simple road network.

    Home --------> Main Road --------> Office
                       |
                       v
                  Shopping Mall

Each location is a NODE.

Each road connecting two locations is an EDGE.

The road network tells us which destinations can be reached
and which routes are available.

The same principle is used in many real-world systems.


EXAMPLE A - GOOGLE MAPS AND ROAD NETWORKS

    Nodes:
        Road intersections and destinations.

    Edges:
        Roads connecting intersections.

    Decisions:
        Which road should be taken next?

    Possible conditions:
        Traffic congestion, road closures, travel distance.

    Goal:
        Reach the destination using a suitable route.


EXAMPLE B - AIRLINE ROUTE NETWORKS

    Nodes:
        Airports.

    Edges:
        Available flight connections.

    Decisions:
        Which connecting flight should be selected?

    Goal:
        Travel from the departure airport to the destination.


EXAMPLE C - SOCIAL NETWORKS

    Nodes:
        People.

    Edges:
        Friendships or professional relationships.

    Goal:
        Understand how individuals and communities
        are connected.

Unlike a workflow, a social graph does not necessarily
have a START node or END node.


EXAMPLE D - BUSINESS APPROVAL WORKFLOWS

    Nodes:
        Submit Request
        Manager Review
        Finance Review
        Approved
        Rejected

    Edges:
        Connections describing the next processing stage.

    Decisions:
        Does the request require financial approval?
        Did the manager approve or reject?

    Goal:
        Reach a properly authorized business outcome.


EXAMPLE E - ENTERPRISE AGENTIC AI

    Nodes:
        Prepare
        AI Investigation
        Execute Tools
        Validate Proposal
        Execute Approved Actions
        Wait for Human Approval
        Report

    Edges:
        Connections defining how the AI workflow progresses.

    Decisions:
        Is there work to do?
        Does Claude need additional information?
        Is human approval required?
        Are any approvals still pending?

    Goal:
        Complete a business activity safely and traceably.

THIS IS THE TYPE OF GRAPH IMPLEMENTED IN graph.py.


=============================================================================
3. WHY A WORKFLOW GRAPH IS DIFFERENT FROM A ROAD MAP
=============================================================================

A road network is primarily concerned with locations
and possible travel paths.

An enterprise workflow graph is concerned with:

    - Processing activities.
    - Information passed between activities.
    - Business decisions.
    - Repeated processing.
    - Waiting for external events.
    - Completion or failure.

In Graph Theory terminology, this workflow is a DIRECTED GRAPH.

A directed graph has connections with a defined direction.

For example:

    prepare ------> agent

means the workflow proceeds from prepare to agent.

It does not automatically allow movement from agent
back to prepare.

However, some connections form cycles.

For example:

    agent ------> tools
      ^             |
      |_____________|

This cycle allows Claude to investigate repeatedly.

A graph containing cycles is not a Directed Acyclic Graph (DAG).

Rex's LangGraph workflow deliberately contains cycles
because AI investigation and human approvals may require
multiple iterations.


=============================================================================
4. THE COMPLETE ENTERPRISE AI WORKFLOW
=============================================================================

The workflow defined in this file can be visualized as:

    START
      |
      v
    prepare
      |
      +---- Nothing to do ----------------------+
      |                                         |
      v                                         |
    agent <-------------------+                 |
      |                       |                 |
      +---- Read tool calls --+                 |
      |          |                              |
      |          v                              |
      |        tools ---------------------------+
      |          |             (only after
      |          |              proposal submitted)
      |          v
      |        plan
      |
      +---- Text only ---> nudge ---> agent
      |                              |
      +---- No proposal after nudge -+
                       |
                       v
                      plan
                       |
                       v
                  execute_auto
                       |
                       v
                request_approvals
                       |
             +---------+----------+
             |                    |
        No approvals        Approval required
             |                    |
             v                    v
           report           await_approval
             |                    |
             |               PAUSE IN MYSQL
             |                    |
             |               Human decision
             |                    |
             |                    v
             |               apply_decisions
             |                    |
             |           +--------+--------+
             |           |                 |
             |       More pending       All decided
             |           |                 |
             |           v                 |
             |       await_approval        |
             |           |                 |
             |           +-----------------+
             |                             |
             +<----------------------------+
             |
             v
            END

NOTE:

    The actual graph routing is defined by
    add_edge() and add_conditional_edges().

    A proposal submitted through submit_proposal
    causes the tools node to route to plan.

    A text-only answer receives one nudge.

    If Claude still provides no tool call after
    that nudge, the graph proceeds to plan
    without a proposal.


=============================================================================
5. WHAT IS LANGGRAPH?
=============================================================================

LangGraph is a software framework for building
stateful workflows using graph-based processing.

The key word is STATEFUL.

In an ordinary Python function, local variables
usually exist only during that function invocation.

In this workflow, important information is carried
between processing stages in a shared graph state.

Examples include:

    - Conversation messages exchanged with Claude.
    - Business facts retrieved from ERP applications.
    - Number of investigation rounds.
    - Claude's structured proposal.
    - Planned business actions.
    - Whether Claude has received a reminder.
    - The final workflow outcome.

LangGraph coordinates transitions between nodes
and maintains the shared state.

When configured with a persistent checkpointer,
it can also preserve execution state between
separate invocations of the graph.


=============================================================================
6. UNDERSTANDING RunState - THE GRAPH'S MEMORY
=============================================================================

The file declares:

    class RunState(TypedDict, total=False):

This defines the structure of the graph's
shared state using Python TypedDict.

The available state attributes are:

    messages:
        Conversation history and tool results.

    rounds:
        Number of tool-processing rounds.

    facts:
        Prepared ERP business information.

    proposal:
        Structured proposal received from Claude.

    actions:
        Business actions produced by deterministic planning.

    nudged:
        Whether Claude has already been reminded
        to submit a structured proposal.

    outcome:
        Final or early workflow outcome.

The declaration:

    total=False

means the TypedDict does not require every
declared field to be present initially.

This allows the workflow state to grow
as processing moves through nodes.


7. WHY messages USES add_messages
-----------------------------------------------------------------------------
The messages field is declared using:

    Annotated[list[AnyMessage], add_messages]

This is important because the graph repeatedly
exchanges messages with Claude.

The add_messages reducer tells LangGraph how to
combine message updates across graph nodes.

For example:

    prepare:
        Adds the initial business worklist message.

    agent:
        Adds Claude's response.

    tools:
        Adds tool execution results.

    nudge:
        Adds a reminder message.

Without the configured message reducer,
a new messages update could replace
previous conversation messages rather than
being combined according to LangGraph's
message-handling rules.

This supports continuity across multiple
Claude investigation rounds.


=============================================================================
8. RunContext - THE RUNTIME ENVIRONMENT
=============================================================================

RunContext is a dataclass containing the
dependencies needed by the graph.

Its fields include:

    run_id
    employee
    cfg
    store
    model
    tool_ctx
    exec_ctx
    trigger
    today

RunState and RunContext serve different purposes.

RUNSTATE:

    Holds information that changes as the
    workflow progresses.

RUNCONTEXT:

    Holds runtime services and configuration
    needed by the workflow nodes.

REAL-LIFE ANALOGY:

    Imagine an employee working through
    a purchase requisition.

    RunState is the employee's working file,
    containing collected information,
    notes, and current progress.

    RunContext is the employee's work environment,
    containing access to ERP systems,
    company policies, tools, and identity.

This separation prevents the graph from
treating every runtime service as business state.


=============================================================================
9. HOW THE GRAPH IS BUILT FOR EVERY RUN
=============================================================================

This is one of the most important architectural
aspects of the implementation.

The graph is not permanently constructed once
and then reused as one universal mutable object.

The Engine reconstructs a graph for each
new execution or approval resumption.

The sequence starts in runner.py.

STEP 1 - A RUN IS REQUESTED

    A user, scheduler, or watch process
    requests an AI employee execution.

    Example:

        engine.start(
            code="replenisher",
            trigger_type="MANUAL",
            triggered_by="buyer"
        )

STEP 2 - THE WORKFORCE RUN IS REGISTERED

    runner.py creates an operational run record
    using Store.

    The run has its own identifier and
    LangGraph thread identifier.

STEP 3 - RUNTIME CONTEXT IS CREATED

    runner.py calls:

        rc = self._run_context(run)

    This prepares:

        - Registered Employee definition.
        - Authenticated ERP ToolContext.
        - ERP execution context.
        - Anthropic model client.
        - Configuration.
        - Store.
        - Business date.
        - Trigger information.

STEP 4 - THE GRAPH BUILDER IS CALLED

    runner.py executes:

        build_graph(rc)

    This calls the build_graph() function
    defined in the current file.

STEP 5 - EMPLOYEE-SPECIFIC TOOLS ARE REGISTERED

    The builder reads:

        e.toolbox.list()

    For Rex, these are the tools registered
    in replenisher/tools.py.

    Another employee may have a completely
    different set of business investigation tools.

STEP 6 - TOOL SCHEMAS ARE PREPARED

    anthropic_tools() creates the tool definitions
    presented to Claude.

    These include the employee's investigation
    tools and the submit_proposal tool.

STEP 7 - MODEL CONFIGURATIONS ARE PREPARED

    The builder creates:

        bound

    for normal tool-enabled investigation.

    It also creates:

        forced

    which configures submit_proposal
    as the requested tool choice.

STEP 8 - NODE FUNCTIONS ARE DEFINED

    Inside build_graph(), Python defines
    the workflow's processing functions.

    Examples:

        prepare()
        agent()
        tools()
        plan()
        report()

    These inner functions can access the
    RunContext and other local variables
    created for this particular graph.

STEP 9 - THE STATE GRAPH IS CREATED

    g = StateGraph(RunState)

    This creates a new graph builder
    using the RunState schema.

STEP 10 - THE NODES ARE ADDED

    The builder registers each processing node.

STEP 11 - THE EDGES ARE ADDED

    Ordinary edges define fixed transitions.

    Conditional edges define transitions
    selected by routing functions.

STEP 12 - THE GRAPH BUILDER IS RETURNED

    return g

    At this stage, build_graph() returns
    a StateGraph builder.

STEP 13 - runner.py COMPILES THE GRAPH

    runner.py executes:

        build_graph(rc).compile(
            checkpointer=saver
        )

    The checkpointer is supplied by
    MySQL-backed PyMySQLSaver.

STEP 14 - THE GRAPH IS INVOKED

    runner.py executes:

        graph.invoke(payload, config)

    The invocation uses the run's
    LangGraph thread_id.

THE MOST IMPORTANT DISTINCTION:

    The graph's structure is reconstructed.

    The run's persistent state is identified
    by the checkpoint thread ID.

    Therefore, rebuilding the graph does not
    necessarily mean restarting the business
    workflow from the beginning.


=============================================================================
10. WHY REBUILD THE GRAPH ON EVERY INVOCATION?
=============================================================================

Consider two employees:

    Rex:
        AI Stores Replenisher.

    Another Employee:
        AI Finance Analyst.

Both employees may use the same sequence:

    prepare -> agent -> tools -> plan -> report

But the activities inside those nodes differ.

For Rex:

    prepare():
        Investigate inventory shortages.

    tools():
        Retrieve inventory, procurement,
        racing, and hospitality information.

    plan():
        Apply replenishment quantity,
        pricing, and approval policies.

For the Finance employee:

    prepare():
        Could investigate financial exceptions.

    tools():
        Could use approved financial lookups.

    plan():
        Could apply financial control rules.

The graph structure can remain consistent
while its registered callbacks and tools differ.

Reconstructing the graph with a new RunContext
also allows the Engine to use the current process's:

    - Runtime dependencies.
    - Database connections.
    - API clients.
    - Model client.
    - Employee configuration.

This is particularly relevant when a run
is resumed by a different process after
a human approval decision.

IMPORTANT:

    Rebuilding the graph is not the same
    as creating a new Workforce run.

    The existing run_id and thread_id are
    reused for a resume operation.


=============================================================================
11. NODES - THE BUSINESS PROCESSING STATIONS
=============================================================================

The graph registers ten nodes:

    prepare
    agent
    nudge
    tools
    plan
    execute_auto
    request_approvals
    await_approval
    apply_decisions
    report

Think of the nodes as workstations
inside a business process.

Each workstation performs a defined task
and passes its results to the next stage.


=============================================================================
12. NODE ONE - prepare
=============================================================================

The prepare node establishes the business
facts for the current AI employee run.

For Rex, this involves investigating
inventory replenishment requirements.

The node first checks whether facts
were already supplied in RunState.

If facts exist:

    They are reconstructed using:

        Facts.from_dict(...)

Otherwise:

    The employee-specific prepare()
    callback is invoked.

The resulting business facts are converted
into JSON-compatible values and recorded
in the Workforce Store.

The node also records the worklist fingerprint
when one is available.

A fingerprint helps the watch mechanism recognize
whether the underlying worklist has changed.

BUSINESS EXAMPLE:

    ERP suggests purchasing 100 bags of horse feed.

    Existing procurement covers 60 bags.

    Net uncovered requirement is 40 bags.

The prepare node makes this information
available to downstream investigation.

IMPORTANT EARLY-EXIT RULE:

    If the facts indicate nothing needs to be done,
    the graph bypasses Claude and proceeds
    directly to report.

This avoids unnecessary model processing,
tool calls, and business transactions.


=============================================================================
13. NODE TWO - agent
=============================================================================

The agent node communicates with Anthropic Claude.

It creates a system message containing:

    - Employee-specific business instructions.
    - Shared Workforce operating rules.
    - Current business date.
    - Employee identity.
    - Run identifier.
    - Trigger description.

It then supplies the conversation messages
contained in RunState.

Claude may decide to:

    - Request information from one or more tools.
    - Submit a structured business proposal.
    - Respond in ordinary text.

The agent node consumes the model's streamed
response and combines the chunks into a message.

It also records:

    - Token usage information.
    - Estimated model cost.
    - Model response metadata.
    - Elapsed model-processing time.
    - Requested tool names.

IMPORTANT:

    The agent node does not itself execute
    an ERP tool.

    Tool-use requests are routed to
    the separate tools node.

    Claude's text responses are not
    automatically treated as actionable
    purchase requisitions.


=============================================================================
14. NODE THREE - tools
=============================================================================

The tools node processes tool-use requests
returned by Claude.

For each requested tool:

    If the tool is submit_proposal:

        The proposal arguments are captured
        and stored in RunState.

    Otherwise:

        The request is passed to run_tool()
        from engine/executor.py.

The executor:

    - Checks whether the tool is allowed.
    - Validates argument names.
    - Invokes the registered Python function.
    - Captures errors.
    - Shapes large results.
    - Returns a ToolOutcome.

The tools node converts the outcome into
a ToolMessage for the model conversation.

Tool execution metadata is recorded
through Store.

BUSINESS EXAMPLE:

    Claude requests:

        price_history(
            sku="HORSE-FEED-001"
        )

The tools node invokes the registered
price_history tool through the executor.

The Procurement API returns historical
purchase order information.

The result is returned to Claude
for further reasoning.

IMPORTANT:

    Tools are invoked through controlled
    Python functions.

    The model cannot directly execute
    arbitrary ERP transactions.


=============================================================================
15. THE AGENT-TOOLS LOOP
=============================================================================

The workflow includes a cycle:

    agent -> tools -> agent

This is one of the most important reasons
to use a graph for Agentic AI.

Consider an inventory investigation.

FIRST ROUND:

    Claude investigates the ERP worklist.

    It requests stock_on_hand.

    The tool returns current inventory data.

SECOND ROUND:

    Claude reviews the results.

    It requests price_history.

    The tool returns recent purchase prices.

THIRD ROUND:

    Claude considers upcoming race meetings.

    It requests upcoming_race_meetings.

    The tool returns scheduled racing activity.

FINAL ROUND:

    Claude has sufficient information.

    It calls submit_proposal.

    The graph proceeds to plan.

The model is not limited to a fixed sequence
of business lookups.

It can select appropriate tools based on
information returned during earlier rounds.

This iterative pattern is commonly called
an agent-tool execution loop.

IMPORTANT:

    The code tracks rounds through RunState.

    When rounds reach MAX_TOOL_ROUNDS,
    subsequent model invocation uses the
    configuration that selects submit_proposal.

    This is intended to limit investigation.

    The precise behavior of the forced tool
    choice also depends on the model integration.

    The graph has an additional LangGraph
    recursion_limit configured in runner.py.


=============================================================================
16. WHAT IS submit_proposal?
=============================================================================

The graph defines:

    PROPOSAL_TOOL = "submit_proposal"

This is a special model-facing tool.

It does not directly call an ERP application.

Instead, it signals that Claude has finished
its investigation and is submitting its
structured recommendation.

The proposal schema comes from:

    employee.proposal_schema

For Rex, the proposal can include:

    - Human-readable summary.
    - Proposed replenishment items.
    - Proposed quantities.
    - Estimated unit costs.
    - Needed-by dates.
    - Business reasons.
    - Items deliberately not ordered.

BUSINESS EXAMPLE:

    Claude has investigated horse feed demand.

    It submits a proposal containing:

        Item ID: 101

        Quantity: 40 bags

        Estimated unit cost: $18.50

        Reason:
            Replenishment required ahead
            of upcoming racing operations.

IMPORTANT:

    submit_proposal does not mean
    the requisition is approved.

    It means the model has submitted
    a recommendation for deterministic review.

    The actual code captures the proposal
    and routes the workflow to plan.


=============================================================================
17. NODE FOUR - nudge
=============================================================================

The nudge node handles a specific
model behavior.

Claude may sometimes answer in ordinary
text instead of calling submit_proposal.

The workflow does not treat that text
as the final structured proposal.

Instead, it sends a reminder:

    "You answered in text. Call submit_proposal
     now with your proposal - the text answer
     is not used."

The graph then returns to agent.

If Claude responds in text again
without a tool call, the graph proceeds
to deterministic planning without a proposal.

BUSINESS PURPOSE:

    Encourage structured recommendations while
    avoiding an unlimited loop of reminders.

IMPORTANT:

    The code allows one nudge.

    It does not keep reminding Claude forever.

    The employee-specific plan() function
    determines what to do if proposal is None.

For Rex, the plan() function has a fallback
based on ERP suggested quantities, subject
to buyer approval.


=============================================================================
18. NODE FIVE - plan
=============================================================================

The plan node is the deterministic
business policy decision point.

It invokes:

    e.plan(
        rc.tool_ctx,
        facts,
        proposal
    )

The e.plan callback belongs to
the registered AI employee.

For Rex, plan() validates:

    - Inventory item eligibility.
    - Proposed quantities.
    - Quantity caps.
    - Estimated unit prices.
    - Price variance tolerance.
    - Monetary approval thresholds.
    - Default needed-by dates.

It produces one or more PlannedAction objects.

Each action is classified as:

    AUTO:
        Eligible for automatic execution.

    APPROVAL:
        Requires human approval.

    SKIP:
        No business execution required.

REAL-LIFE ANALOGY:

    Claude is the employee preparing
    a purchase recommendation.

    plan() is the company's purchasing
    policy and internal control mechanism.

The recommendation is evaluated against
rules that exist independently of
the employee's judgment.

IMPORTANT:

    The model does not decide its
    own approval authority.

    The deterministic plan() function
    determines the action disposition.


=============================================================================
19. NODE SIX - execute_auto
=============================================================================

The execute_auto node processes
the PlannedAction collection.

For actions classified AUTO:

    It calls carry_out().

For actions classified SKIP:

    It records the action as not executed.

Actions requiring APPROVAL are not
executed by this node.

The carry_out() helper:

    - Checks for an existing recorded action.
    - Creates an execution record when appropriate.
    - Invokes the employee-specific execute() callback.
    - Records the execution result.
    - Stores a resulting document when supplied.
    - Adds an execution step to the run history.

BUSINESS EXAMPLE:

    Rex proposes purchasing 40 bags
    of horse feed at $18.50 per bag.

    Estimated amount:

        $740.00

    If all deterministic policies pass,
    the action may be classified AUTO.

    The Workforce Engine can create
    the Procurement requisition.

IMPORTANT:

    Rex's execute() creates a requisition.

    It does not create a purchase order.

    The subsequent purchasing process
    remains governed by Procurement.

EXECUTION SAFEGUARD:

    carry_out() checks whether the action
    already has an execution record.

    An existing action is not blindly repeated.

    If an action remains marked EXECUTING
    after a process interruption, the code
    marks it FAILED and requires the ERP
    outcome to be investigated manually.

    This reduces duplicate execution risk,
    but does not by itself establish complete
    exactly-once ERP transaction guarantees.


=============================================================================
20. NODE SEVEN - request_approvals
=============================================================================

The request_approvals node identifies
actions classified APPROVAL.

For each such action, it calls:

    store.create_approval(...)

The approval record includes information
associated with:

    - Run identifier.
    - Employee.
    - Proposed action.
    - Required approval role.
    - Escalation period.
    - Approval expiration period.

For Rex, the intended approver role is:

    PROCUREMENT_MANAGE

If pending approvals exist:

    The run is marked WAITING_APPROVAL.

The Store records an approval step.

The worklist fingerprint is refreshed
when the employee uses watch monitoring.

BUSINESS EXAMPLE:

    Rex proposes a requisition worth $1,250.

    Its automatic execution threshold is $750.

    The action requires buyer approval.

    An approval record is created.

IMPORTANT:

    This node creates approval requests.

    It does not impersonate a buyer
    or automatically approve the action.

    The approval interface and authorization
    logic exist outside this node.


=============================================================================
21. NODE EIGHT - await_approval
=============================================================================

The await_approval node introduces
a human decision into the workflow.

It calls:

    interrupt(...)

with information identifying:

    - The current run.
    - The number of pending approvals.

LangGraph interrupt() suspends graph execution.

Because runner.py compiles the graph with
a MySQL checkpointer, the graph's state
can be persisted for later resumption.

REAL-LIFE ANALOGY:

    Imagine an employee preparing
    a purchase request.

    The request requires manager approval.

    The employee places the request
    in the manager's inbox and stops
    further processing.

    The business process does not disappear.

    It remains pending until a decision
    becomes available.

The LangGraph interrupt serves
a similar role.

IMPORTANT:

    The graph does not need to keep a Python
    thread continuously waiting for the buyer.

    The invocation can stop at the interrupt.

    A later process can resume the workflow
    using the saved LangGraph thread state.


=============================================================================
22. HOW MYSQL CHECKPOINTING WORKS
=============================================================================

Graph state persistence is coordinated
by runner.py.

The runner uses:

    PyMySQLSaver

The graph is compiled with:

    compile(checkpointer=saver)

Each Workforce run has a LangGraph
thread identifier.

The thread identifier is supplied through:

    config["configurable"]["thread_id"]

This connects graph execution with
its persistent checkpoint history.

CONCEPTUAL PROCESS:

    Run begins
        |
        v
    Graph executes
        |
        v
    Business state evolves
        |
        v
    Checkpoint is saved
        |
        v
    Approval interrupt
        |
        v
    Process can stop
        |
        v
    Approval decision recorded
        |
        v
    Runner reconstructs graph
        |
        v
    Original thread ID reused
        |
        v
    Saved state restored
        |
        v
    Graph continues

IMPORTANT DISTINCTION:

    Store records operational business information,
    such as runs, approvals, actions, and history.

    PyMySQLSaver stores LangGraph execution state.

These are related but distinct persistence
responsibilities.


=============================================================================
23. NODE NINE - apply_decisions
=============================================================================

When a paused run resumes, the graph
continues to apply_decisions.

This node reads approval records
from the Workforce Store.

For each decided approval:

    APPROVED:

        The approved action is executed.

        If the approval contains an edited payload,
        the edited business values replace
        the original action payload.

    REJECTED OR EXPIRED:

        The action is recorded as not executed.

    PENDING:

        The action is left unresolved.

The node also avoids processing an action
that already has an execution record.

BUSINESS EXAMPLE:

    Rex originally proposes:

        60 bags of horse feed.

    A buyer reviews the request
    and changes the quantity to:

        45 bags.

    The approval record contains
    the edited payload.

    apply_decisions uses that edited payload
    when executing the approved action.

IMPORTANT:

    The node trusts the approval records
    supplied by the Store.

    It does not itself authenticate
    the human approver.

    Approval permissions and buyer-edit
    validation must be enforced by
    the surrounding Workforce application.


=============================================================================
24. THE HUMAN APPROVAL LOOP
=============================================================================

The workflow includes another cycle:

    await_approval
          |
          v
    apply_decisions
          |
          +---- More approvals pending ----+
          |                                |
          +<-------------------------------+
          |
          v
        report
        (when all are decided)

This supports AI employees that produce
multiple actions requiring separate decisions.

EXAMPLE:

    An AI employee produces three actions.

    Action A:
        Approved.

    Action B:
        Rejected.

    Action C:
        Still pending.

After resumption:

    Action A can be processed.

    Action B is recorded as not executed.

    Action C remains pending.

The graph pauses again until the
remaining approval is decided.

IMPORTANT:

    The graph does not require every
    approval to be approved.

    It requires the pending approvals
    to be resolved before reporting
    the run as complete.


=============================================================================
25. NODE TEN - report
=============================================================================

The report node finalizes the run.

If the prepared Facts indicate
that there was nothing to do:

    The run is marked:

        NOTHING_TO_DO

Otherwise, the node reads the recorded
business actions and calculates:

    - Number of completed actions.
    - Number of actions not carried out.
    - Number of failed actions.

It constructs a human-readable summary.

EXAMPLE:

    2 action(s) done,
    1 not carried out,
    0 failed.

The run is then marked:

    COMPLETED

with the relevant summary and
completion timestamp.

IMPORTANT:

    COMPLETED means the graph's workflow
    reached its normal reporting stage.

    It does not necessarily mean
    every business action succeeded.

    Individual action failures are
    included in the final tally.

The node also refreshes the watch
fingerprint where applicable.


=============================================================================
26. HOW EDGES DEFINE THE WORKFLOW
=============================================================================

The graph is constructed using:

    g = StateGraph(RunState)

Nodes are registered using:

    g.add_node(name, fn)

Connections are registered using:

    g.add_edge(...)

or:

    g.add_conditional_edges(...)

TWO TYPES OF CONNECTIONS ARE USED.


TYPE A - UNCONDITIONAL EDGE

    Example:

        g.add_edge(
            "plan",
            "execute_auto"
        )

Meaning:

    After plan finishes, the workflow
    proceeds to execute_auto.

There is no routing decision at this edge.


TYPE B - CONDITIONAL EDGE

    Example:

        g.add_conditional_edges(
            "prepare",
            ...,
            {
                "report": "report",
                "agent": "agent"
            }
        )

Meaning:

    The destination depends on the
    current graph state.

If there is nothing to do:

    prepare -> report

Otherwise:

    prepare -> agent

REAL-LIFE ANALOGY:

    An unconditional edge is like
    a road with one continuation.

    A conditional edge is like
    an intersection where a rule
    determines which direction to take.


=============================================================================
27. THE ROUTING FUNCTIONS
=============================================================================

The graph uses routing functions
to make decisions about the next node.

route_agent():

    If Claude returned tool calls:

        Go to tools.

    If Claude returned text and
    has not been nudged:

        Go to nudge.

    If Claude returned text after
    already being nudged:

        Go to plan.


route_tools():

    If the proposal has been captured:

        Go to plan.

    Otherwise:

        Return to agent.


route_pending():

    If the Store reports pending approvals:

        Go to await_approval.

    Otherwise:

        Go to report.

IMPORTANT:

    These routing decisions are made
    by deterministic Python functions.

    They are not decided by Claude
    through unrestricted instructions.

This is an important enterprise
governance characteristic.


=============================================================================
28. HOW START AND END WORK
=============================================================================

LangGraph supplies two special markers:

    START

    END

START:

    Represents the entry point
    into graph execution.

    The first configured edge is:

        START -> prepare

END:

    Represents normal completion
    of the workflow.

    The final edge is:

        report -> END

These are framework markers,
not regular business processing nodes.

The workflow can reach END through
different business paths.

Examples:

    No inventory shortages:

        START -> prepare -> report -> END

    Automatic replenishment:

        START -> prepare -> agent -> tools
        -> plan -> execute_auto
        -> request_approvals -> report -> END

    Human approval:

        START -> prepare -> agent -> tools
        -> plan -> execute_auto
        -> request_approvals -> await_approval
        -> apply_decisions -> report -> END

The examples omit optional investigation loops
and additional approval cycles for readability.


=============================================================================
29. HOW AI MODEL INSTRUCTIONS ARE CONSTRUCTED
=============================================================================

The graph creates a SystemMessage
through system_message().

The system message combines:

    - The employee's prompt.
    - Shared Workforce operating rules.
    - Current run information.

The shared Workforce rules tell Claude:

    - Use registered tools.
    - Do not invent business figures.
    - Perform focused investigations.
    - Submit a structured proposal.
    - Leave ERP changes to the Workforce Engine.

The employee-specific prompt supplies
its own domain instructions.

For Rex:

    Those instructions concern
    inventory replenishment.

For another AI employee:

    The prompt may describe
    a different enterprise business process.

IMPORTANT:

    Shared operating rules promote
    consistent behavior across AI employees.

    However, prompt instructions alone
    are not security enforcement.

    Real controls exist in the executor,
    deterministic planning, approval
    workflow, and ERP authorization layer.


=============================================================================
30. ANTHROPIC TOOL SCHEMAS AND PROMPT CACHING
=============================================================================

anthropic_tools() prepares the tool schemas
used when invoking Claude.

The schemas consist of:

    - Registered employee investigation tools.
    - The special submit_proposal tool.

The investigation tools are sorted by name
before building the schema collection.

When ANTHROPIC_PROMPT_CACHE is enabled,
the graph adds ephemeral cache-control
metadata to the appropriate model inputs.

The system message also applies cache-control
metadata to its stable content.

BUSINESS PURPOSE:

    Reuse stable model input content where
    supported by the Anthropic integration.

Potential benefits include reduced repeated
prompt processing and associated costs,
depending on provider behavior.

IMPORTANT:

    Prompt caching does not mean the
    business workflow state is stored there.

    LangGraph checkpoints and prompt caching
    are different concepts.

    Prompt caching concerns model input reuse.

    Checkpointing concerns workflow state
    persistence and resumption.


=============================================================================
31. WHY THE GRAPH IS NOT SIMPLY A CHATBOT
=============================================================================

A conventional chatbot often follows:

    User asks question
          |
          v
    LLM generates answer
          |
          v
    Display answer

This graph implements a more extensive
enterprise business workflow.

    Business condition
          |
          v
    Prepare authoritative ERP facts
          |
          v
    AI investigates with controlled tools
          |
          v
    AI submits structured proposal
          |
          v
    Deterministic policy validation
          |
          v
    Automatic execution or human approval
          |
          v
    Authenticated ERP transaction
          |
          v
    Operational outcome and audit records

The difference is fundamental.

The goal is not merely to answer a question.

The goal is to complete or coordinate
a governed business activity.

This is why LangGraph's state,
conditional routing, cycles, and
interrupt capabilities are useful.


=============================================================================
32. REAL-LIFE COMPARISON - RESTAURANT ORDER PROCESSING
=============================================================================

Consider a restaurant receiving a large
catering order.

NODE 1 - RECEIVE ORDER

    Understand the customer request.

NODE 2 - CHECK INVENTORY

    Determine whether ingredients are available.

NODE 3 - CONSULT SUPPLIERS

    Investigate missing ingredients.

NODE 4 - PREPARE PURCHASE REQUEST

    Recommend quantities and costs.

NODE 5 - APPLY SPENDING POLICY

    Determine whether management approval
    is required.

NODE 6 - EXECUTE APPROVED PURCHASES

    Submit authorized purchasing requests.

NODE 7 - WAIT FOR MANAGER

    Pause when approval is necessary.

NODE 8 - RECORD OUTCOME

    Record the completed business process.

This is structurally similar to Rex's workflow.

The difference is that Rex's AI reasoning
and enterprise integration are performed
through software.

Graph Theory provides a common way to
describe the sequence and dependencies.


=============================================================================
33. REAL-LIFE COMPARISON - HOSPITAL PATIENT CARE
=============================================================================

Consider a hospital treatment process.

    Patient arrives
          |
          v
    Initial assessment
          |
          v
    Order diagnostic tests
          |
          v
    Review test results
          |
          +---- More testing needed ----+
          |                             |
          +<----------------------------+
          |
          v
    Prepare treatment recommendation
          |
          v
    Clinical authorization
          |
          v
    Treatment
          |
          v
    Discharge or continued care

This resembles the architecture
of an agentic workflow.

The investigation loop is similar to:

    agent <-> tools

The authorization stage is conceptually
similar to:

    plan -> await_approval

IMPORTANT:

    This is an architectural analogy,
    not a claim that clinical decisions
    can be safely delegated to an LLM.

    Healthcare workflows require
    their own clinical safeguards,
    professional authority, and
    regulatory controls.


=============================================================================
34. REAL-LIFE COMPARISON - SUPPLY CHAIN OPERATIONS
=============================================================================

A warehouse replenishment process may follow:

    Identify shortage
          |
          v
    Check existing orders
          |
          v
    Review expected demand
          |
          v
    Estimate replenishment quantity
          |
          v
    Check purchasing policy
          |
          +---- Within authority ----+
          |                          |
          v                          v
    Buyer approval             Automatic request
          |                          |
          +------------+-------------+
                       |
                       v
                 ERP transaction
                       |
                       v
                  Final report

Rex's graph represents these types
of operational dependencies.

The same workflow structure can
be reused by another AI employee
with different business logic.


=============================================================================
35. WHY CHECKPOINTING MATTERS IN BUSINESS WORKFLOWS
=============================================================================

Many enterprise processes cannot finish
in one uninterrupted execution.

Consider a purchase requisition requiring
a buyer's approval.

The buyer may respond:

    - In five minutes.
    - Several hours later.
    - The following day.

A conventional synchronous function
should not remain blocked throughout
that entire waiting period.

LangGraph interrupt() makes it possible
to suspend the workflow.

MySQL checkpointing preserves the
information needed for resumption.

The approval interface records
the human decision.

runner.py then submits a resume command.

The graph continues from the saved
workflow state.

BUSINESS BENEFIT:

    Long-running business processes
    can cross application requests
    and process restarts.

IMPORTANT:

    Checkpointing preserves workflow state.

    It does not independently guarantee
    that external ERP operations execute
    exactly once.

    This graph includes separate
    recorded-action checks to reduce
    duplicate execution risks.


=============================================================================
36. HOW THE GRAPH SUPPORTS MULTIPLE AI EMPLOYEES
=============================================================================

The shared graph does not directly import
Rex's replenishment functions.

Instead, it uses the registered
Employee object.

Examples:

    e.prepare(...)
    e.plan(...)
    e.execute(...)

The Employee definition supplies
the appropriate callbacks.

For Rex:

    prepare:
        Inventory shortage preparation.

    plan:
        Replenishment policy validation.

    execute:
        Purchase requisition creation.

Another employee could supply
a different set of callbacks.

This creates an important architectural
separation:

    Shared workflow:
        graph.py

    Employee-specific capabilities:
        employee.py

    Employee investigation tools:
        tools.py

    Shared tool execution:
        executor.py

    Execution lifecycle:
        runner.py

BUSINESS BENEFIT:

    Multiple AI employees can participate
    in the same Workforce architecture
    without duplicating the orchestration
    framework for each business domain.


=============================================================================
37. IMPORTANT TECHNICAL AND GOVERNANCE BOUNDARIES
=============================================================================

A. MODEL REASONING IS NOT BUSINESS AUTHORIZATION

    Claude recommends actions.

    Deterministic Python code evaluates
    the proposal against business policies.

B. MODEL TOOLS ARE EXPLICITLY REGISTERED

    Claude can request only the tools
    exposed through the tool schemas.

    The executor separately checks
    the runtime allowlist.

C. PROPOSAL SUBMISSION IS NOT EXECUTION

    submit_proposal only captures
    structured recommendation data.

D. HUMAN APPROVAL IS EXPLICIT

    Actions requiring APPROVAL are
    not executed by execute_auto.

E. GRAPH STATE IS CHECKPOINTED

    Runner supplies the MySQL checkpointer.

F. EXECUTION RECORDS ARE CHECKED

    carry_out avoids blindly repeating
    previously recorded actions.

G. APPROVALS CAN BE RESUMED

    The graph can pause using interrupt()
    and continue after a resume command.

H. BUSINESS DATA REMAINS ERP-AUTHORITATIVE

    Model reasoning does not replace
    authoritative Inventory or Procurement data.

I. MODEL COST AND USAGE ARE TRACKED

    The agent node records usage
    and estimated costs through Store.

J. COMPLETION DOES NOT MEAN EVERY ACTION SUCCEEDED

    The report node can mark the workflow
    COMPLETED while recording individual
    failed actions.

K. MAX_TOOL_ROUNDS IS AN INVESTIGATION CONTROL

    It influences the model's tool choice.

    It is not an absolute execution-time limit.

L. GRAPH RECONSTRUCTION IS NOT A NEW RUN

    Reusing a checkpoint thread_id allows
    a newly constructed graph to resume
    existing persistent workflow state.


=============================================================================
38. COMPLETE BUSINESS EXAMPLE - REX REPLENISHES HORSE FEED
=============================================================================

Assume Rex is triggered on December 1, 2026.

INVENTORY CONDITIONS:

    Horse feed on hand:
        35 bags

    ERP reorder point:
        50 bags

    ERP suggested replenishment:
        100 bags

    Existing procurement coverage:
        60 bags

    Net uncovered requirement:
        40 bags

STEP 1 - START

    runner.py starts a new Rex run.

STEP 2 - BUILD GRAPH

    build_graph() constructs Rex's workflow.

    It registers the same standard nodes
    used by all Workforce employees.

    It binds Rex's own investigation tools
    and proposal schema.

STEP 3 - PREPARE

    Rex retrieves the inventory facts
    and constructs the worklist.

STEP 4 - AGENT INVESTIGATION

    Claude examines the worklist.

STEP 5 - READ TOOLS

    Claude may investigate stock locations,
    recent purchase prices, and race meetings.

STEP 6 - CONTINUE INVESTIGATION

    Tool results are returned to Claude.

    Claude may request further information.

STEP 7 - SUBMIT PROPOSAL

    Claude proposes:

        40 bags of horse feed.

        Estimated unit cost:
            $18.50

        Total estimated value:
            $740.00

STEP 8 - DETERMINISTIC PLAN

    Rex validates the quantity and price.

    With the default AUTO_LIMIT of $750
    and no other escalation reasons,
    the action is classified AUTO.

STEP 9 - AUTOMATIC EXECUTION

    execute_auto calls Rex's execute().

    The authenticated Procurement API
    creates the purchase requisition.

STEP 10 - APPROVAL CHECK

    There are no pending Workforce approvals.

STEP 11 - REPORT

    The Engine records the execution outcome.

STEP 12 - END

    The graph reaches END.

ALTERNATIVE SCENARIO:

    Suppose the proposed requisition is $1,250.

    The same graph is used.

    However, plan() classifies the action
    as APPROVAL.

    request_approvals creates a buyer request.

    await_approval pauses the graph.

    A Procurement buyer later approves,
    edits, rejects, or allows the request
    to expire.

    apply_decisions processes the decision.

    report records the final outcome.

IMPORTANT:

    The graph structure has not changed.

    Only the route through the graph
    changed based on business conditions.


=============================================================================
39. FUNCTIONAL RESPONSIBILITY MATRIX
=============================================================================

Component               Business / Technical Responsibility
-----------------------------------------------------------------------------
RunState                Shared workflow state.

RunContext              Runtime dependencies and execution context.

proposal_spec()         Describes submit_proposal for the model.

anthropic_tools()       Builds model-facing tool schemas.

system_message()        Constructs employee and Workforce instructions.

plain()                 Converts values into JSON-compatible data.

build_graph()           Constructs the graph for a run invocation.

prepare                 Prepares authoritative business facts.

agent                   Invokes Claude and records model usage.

route_agent             Routes Claude responses.

nudge                   Requests a structured proposal after text output.

tools                   Executes investigation tools and captures proposals.

route_tools             Decides whether to investigate again or plan.

plan                    Applies employee-specific deterministic policies.

carry_out               Performs and records authorized business actions.

record_not_done         Records actions that are not executed.

execute_auto            Executes AUTO actions and records SKIP actions.

refresh_fingerprint     Updates the worklist fingerprint for monitoring.

request_approvals       Creates human approval requests.

route_pending           Routes according to pending approval count.

await_approval          Pauses the graph for a human decision.

apply_decisions         Applies approved, rejected, or expired decisions.

report                  Finalizes the run and summarizes outcomes.

StateGraph              LangGraph graph construction framework.

START                   Graph entry marker.

END                     Graph completion marker.


=============================================================================
40. FINAL ARCHITECTURAL SUMMARY
=============================================================================

graph.py defines a reusable business workflow
for Enterprise AI employees.

It uses fundamental Graph Theory concepts:

    NODES:
        Business processing stages.

    DIRECTED EDGES:
        Defined processing transitions.

    CONDITIONAL EDGES:
        Rule-based routing decisions.

    CYCLES:
        Repeated AI investigation and
        human approval processing.

    STATE:
        Business information maintained
        across workflow stages.

    CHECKPOINTS:
        Persisted workflow state used
        during interruption and resumption.

The graph is constructed for each invocation,
using the current employee's runtime context.

On a new run, execution begins at START.

On a valid resume, the same workflow
structure is reconstructed and the saved
LangGraph thread state is reused.

The result is an enterprise execution model
that combines:

    - AI reasoning.
    - Controlled ERP investigation.
    - Structured action proposals.
    - Deterministic policy enforcement.
    - Human-in-the-loop approvals.
    - Authenticated business execution.
    - Persistent workflow state.
    - Operational traceability.

THE CENTRAL ARCHITECTURAL IDEA:

    Graph Theory determines how activities
    are connected and how a process progresses.

    LangGraph implements that model in Python.

    Claude supplies business reasoning.

    Employee-specific Python functions
    enforce business policy.

    The Workforce Engine controls execution.

    Human approvers retain authority
    over actions requiring approval.

    The ERP remains the authoritative
    system of record.

This is the distinction between using
an LLM as a conversational assistant
and building a governed Enterprise
Agentic AI Workforce.

=============================================================================
"""

import json
import logging
import time
from dataclasses import dataclass
from datetime import date
from typing import Annotated, Any, TypedDict

from langchain_core.messages import AIMessage, AnyMessage, HumanMessage, SystemMessage, ToolMessage, message_chunk_to_message
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from langgraph.types import interrupt

from ..db import to_json
from ..employees.base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..platform.capture import collect
from ..platform.tools import ToolContext, ToolSpec
from ..platform.wire import in_step, step
from .executor import run_tool
from .store import Store, utcnow
from .usage import Usage

log = logging.getLogger(__name__)

EPHEMERAL = {"type": "ephemeral"}
PROPOSAL_TOOL = "submit_proposal"

WORKFORCE_RULES = """

## How you work (all AI employees of the Rollingstone Turf Club)
- You are a digital employee with your own Keycloak service account. Every lookup you make is recorded, and every
  change to the ERP is made by the workforce engine after its policy - and, where required, a person - approves it.
- Use only your tools. Never guess figures: every number you use must come from the worklist or a tool result.
- Be efficient: a handful of well-chosen lookups, not every lookup for every row.
- Finish by calling submit_proposal exactly once. Its text is read by the person who approves your work, so write it
  for them: concrete, short, no markdown.
"""
BUDGET_NOTE = "You have used every lookup allowed for this run. Call submit_proposal now with what you have."
NUDGE = "You answered in text. Call submit_proposal now with your proposal - the text answer is not used."


class RunState(TypedDict, total=False):
    messages: Annotated[list[AnyMessage], add_messages]
    rounds: int
    facts: dict
    proposal: dict | None
    actions: list[dict]
    nudged: bool
    outcome: str


@dataclass
class RunContext:
    run_id: int
    employee: Employee
    cfg: Any
    store: Store
    model: Any
    tool_ctx: ToolContext
    exec_ctx: ExecContext
    trigger: str
    today: date
    capture: bool = False        # store each Messages API exchange in workforce.api_exchange (platform/capture.py)


def proposal_spec(employee: Employee) -> dict[str, Any]:
    return {"name": PROPOSAL_TOOL,
            "description": "Submit your finished proposal for this run. Call it exactly once, at the end. The workforce "
                           "policy checks it and carries it out, or sends it to a person for approval.",
            "input_schema": employee.proposal_schema}


def anthropic_tools(tools: list[ToolSpec], employee: Employee, cache: bool) -> list[dict[str, Any]]:
    schemas = [t.anthropic_schema() for t in sorted(tools, key=lambda t: t.name)] + [proposal_spec(employee)]
    if cache:
        schemas[-1] = {**schemas[-1], "cache_control": EPHEMERAL}
    return schemas


def system_message(rc: RunContext, budget_spent: bool) -> SystemMessage:
    stable = {"type": "text", "text": rc.employee.prompt.strip() + WORKFORCE_RULES}
    if rc.cfg.ANTHROPIC_PROMPT_CACHE:
        stable["cache_control"] = EPHEMERAL
    tail = (f"Today is {rc.today.isoformat()} ({rc.cfg.CLUB_TIMEZONE}). This is run #{rc.run_id} of "
            f"{rc.employee.name}, the {rc.employee.title}, started by {rc.trigger}.")
    if budget_spent:
        tail += "\n\n" + BUDGET_NOTE
    return SystemMessage(content=[stable, {"type": "text", "text": tail}])


def plain(value: Any) -> Any:
    """JSON round trip: Decimals and dates become plain JSON so the checkpoint and the audit hold the same values."""
    return json.loads(to_json(value))


def build_graph(rc: RunContext) -> StateGraph:
    e, store, cfg = rc.employee, rc.store, rc.cfg
    allowed = {t.name: t for t in e.toolbox.list()}
    schemas = anthropic_tools(e.toolbox.list(), e, cfg.ANTHROPIC_PROMPT_CACHE)
    bound = rc.model.bind_tools(schemas)
    forced = rc.model.bind_tools(schemas, tool_choice=PROPOSAL_TOOL)

    # ------------------------------------------------------------------ prepare
    def prepare(state: RunState) -> dict[str, Any]:
        if state.get("facts"):
            facts = Facts.from_dict(state["facts"])        # computed by the watch trigger that started this run
        else:
            facts = e.prepare(rc.tool_ctx)
        data = plain(facts.to_dict())
        store.set_run(rc.run_id, facts_json=to_json(data))
        if facts.fingerprint is not None:   # the watch only starts a new run when the worklist changes from this one
            store.set_fingerprint(e.code, facts.fingerprint)
        store.step(rc.run_id, "prepare", facts.headline or "Worklist prepared")
        if facts.empty:
            return {"facts": data, "outcome": "NOTHING_TO_DO", "rounds": 0}
        task = (f"WORKLIST for {rc.today.isoformat()} (JSON):\n{json.dumps(data['data'], ensure_ascii=False)}\n\n"
                f"Investigate what you need with your tools, then call {PROPOSAL_TOOL}.")
        return {"facts": data, "messages": [HumanMessage(content=task)], "rounds": 0, "nudged": False}

    # ------------------------------------------------------------------ agent / tools loop
    def agent(state: RunState) -> dict[str, Any]:
        rounds = state.get("rounds", 0)
        budget_spent = rounds >= cfg.MAX_TOOL_ROUNDS
        model = forced if (budget_spent or state.get("nudged")) else bound
        messages = [system_message(rc, budget_spent), *state["messages"]]
        started = time.monotonic()
        merged = None
        with collect() as exchanges:                    # the HTTP exchanges of this round, as they travelled
            try:
                for chunk in model.stream(messages):
                    merged = chunk if merged is None else merged + chunk
            finally:
                if rc.capture:                          # kept even when the call failed - the error is part of the lesson
                    for ex in exchanges:
                        try:
                            store.api_exchange(rc.run_id, e.code, rounds + 1, ex, cfg.CAPTURE_MAX_BYTES)
                        except Exception:  # noqa: BLE001 - capture never stops a run
                            log.exception("Could not store a captured API exchange of run %s", rc.run_id)
        if merged is None:
            raise RuntimeError("The model returned an empty stream")
        message = message_chunk_to_message(merged)
        usage = Usage.from_message(message)
        meta = getattr(message, "response_metadata", {}) or {}
        store.usage(rc.run_id, e.code, cfg.ANTHROPIC_MODEL, rounds + 1, usage, usage.cost(cfg), meta.get("stop_reason"),
                    message.id, int((time.monotonic() - started) * 1000))
        names = [c["name"] for c in message.tool_calls]
        store.step(rc.run_id, "agent", f"Claude round {rounds + 1}: " + (", ".join(names) if names else "answered in text"),
                   (message.text or "").strip()[:2000] or None)
        return {"messages": [message]}

    def route_agent(state: RunState) -> str:
        last = state["messages"][-1]
        if isinstance(last, AIMessage) and last.tool_calls:
            return "tools"
        return "plan" if state.get("nudged") else "nudge"

    def nudge(state: RunState) -> dict[str, Any]:
        return {"messages": [HumanMessage(content=NUDGE)], "nudged": True}

    def tools(state: RunState) -> dict[str, Any]:
        last = state["messages"][-1]
        rounds = state.get("rounds", 0) + 1
        results, proposal = [], state.get("proposal")
        for call in last.tool_calls:
            if call["name"] == PROPOSAL_TOOL:
                proposal = plain(call.get("args") or {})
                results.append(ToolMessage(content="Proposal received. Thank you - the workforce policy takes it from here.",
                                           tool_call_id=call["id"], name=PROPOSAL_TOOL))
                continue
            with step(tool_use_id=call["id"], tool_name=call["name"]):     # tags the ERP calls this lookup makes
                outcome = run_tool(call, allowed, rc.tool_ctx)
            store.tool_call(rc.run_id, rounds, outcome)
            results.append(ToolMessage(content=outcome.model_text, tool_call_id=call["id"], name=call["name"],
                                       status="success" if outcome.status == "OK" else "error"))
        store.set_run(rc.run_id, rounds=rounds)
        return {"messages": results, "rounds": rounds, "proposal": proposal}

    def route_tools(state: RunState) -> str:
        return "plan" if state.get("proposal") is not None else "agent"

    # ------------------------------------------------------------------ deterministic policy and execution
    def plan(state: RunState) -> dict[str, Any]:
        facts = Facts.from_dict(state["facts"])
        proposal = state.get("proposal")
        actions = e.plan(rc.tool_ctx, facts, proposal)
        store.set_run(rc.run_id, proposal_json=to_json(proposal) if proposal is not None else None)
        counts = {m: sum(1 for a in actions if a.mode == m) for m in (AUTO, APPROVAL, SKIP)}
        store.step(rc.run_id, "plan", f"Policy: {counts[AUTO]} automatic, {counts[APPROVAL]} for approval, {counts[SKIP]} skipped",
                   "\n".join(f"[{a.mode}] {a.title}" + (f" - {'; '.join(a.reasons)}" if a.reasons else "") for a in actions)
                   or ("No proposal from the AI." if proposal is None else None))
        return {"actions": plain([a.to_dict() for a in actions])}

    def carry_out(action: PlannedAction, mode: str, approval_id: int | None, approved_by: str | None) -> None:
        existing = store.action(rc.run_id, action.key)
        if existing is not None:
            if existing["status"] == "EXECUTING":   # the process stopped during the ERP call: never repeat it blindly
                store.finish_action(existing["id"], "FAILED", None, None,
                                    "The process stopped during the ERP call - check the ERP before doing this by hand.")
            return
        action_id = store.begin_action(rc.run_id, action.key, approval_id, e.code, e.client_id, action.kind, mode, action.title,
                                       action.payload, action.amount)
        if action_id is None:
            return
        rc.exec_ctx.approved_by = approved_by
        try:
            with step(action_key=action.key):                   # tags the ERP write(s) this action makes
                result = e.execute(rc.exec_ctx, action)
        except Exception as ex:  # noqa: BLE001 - a failed action is recorded, the run goes on
            log.exception("Action %s of run %s failed", action.key, rc.run_id)
            result = ActionResult("FAILED", error=f"{ex.__class__.__name__}: {ex}"[:1000])
        store.finish_action(action_id, result.status, result.erp_reference, result.response, result.error)
        if result.status == "DONE" and result.document:
            store.document(rc.run_id, action_id, e.code, result.document)
        store.step(rc.run_id, "execute", f"{'Done' if result.status == 'DONE' else 'FAILED'}: {action.title}",
                   result.erp_reference if result.status == "DONE" else result.error)

    def record_not_done(action: PlannedAction, mode: str, approval_id: int | None, why: str) -> None:
        if store.action(rc.run_id, action.key) is None:
            aid = store.begin_action(rc.run_id, action.key, approval_id, e.code, e.client_id, action.kind, mode, action.title,
                                     action.payload, action.amount, status="SKIPPED")
            if aid is not None:
                store.step(rc.run_id, "execute", f"{mode.title()}: {action.title}", why)

    def execute_auto(state: RunState) -> dict[str, Any]:
        for d in state.get("actions") or []:
            a = PlannedAction.from_dict(d)
            if a.mode == AUTO:
                carry_out(a, "AUTO", None, None)
            elif a.mode == SKIP:
                record_not_done(a, "SKIPPED", None, "; ".join(a.reasons) or a.summary)
        return {}

    def refresh_fingerprint() -> None:
        """After acting (or asking), remember the worklist as it is NOW - items the AI deliberately left out stay on it,
        and the watch must not start a new run for them every few minutes."""
        if not e.watch_interval(cfg):
            return
        try:
            store.set_fingerprint(e.code, e.prepare(rc.tool_ctx).fingerprint or "")
        except Exception:  # noqa: BLE001 - only an optimisation of the watch
            log.warning("Could not refresh the watch fingerprint of %s", e.code, exc_info=True)

    def request_approvals(state: RunState) -> dict[str, Any]:
        created = 0
        for d in state.get("actions") or []:
            a = PlannedAction.from_dict(d)
            if a.mode == APPROVAL:
                store.create_approval(rc.run_id, e.code, a, e.approver_role, e.escalate_minutes(cfg), e.expire_hours(cfg))
                created += 1
        pending = store.pending_of_run(rc.run_id)
        if pending:
            store.set_run(rc.run_id, status="WAITING_APPROVAL")
            store.step(rc.run_id, "approval", f"Waiting for {pending} approval(s) by a {e.approver_label}",
                       f"The run is paused (checkpointed in MySQL) until each is approved, rejected or expires after "
                       f"{e.expire_hours(cfg)} hours. Escalation to TC_ADMIN after {e.escalate_minutes(cfg)} minutes.")
            refresh_fingerprint()
        return {}

    def route_pending(state: RunState) -> str:
        return "await_approval" if store.pending_of_run(rc.run_id) else "report"

    def await_approval(state: RunState) -> dict[str, Any]:
        interrupt({"run_id": rc.run_id, "pending": store.pending_of_run(rc.run_id)})
        return {}

    def apply_decisions(state: RunState) -> dict[str, Any]:
        store.set_run(rc.run_id, status="RUNNING")
        planned = {d["key"]: PlannedAction.from_dict(d) for d in state.get("actions") or []}
        for ap in store.approvals_of_run(rc.run_id):
            if ap["status"] == "PENDING" or store.action(rc.run_id, ap["action_key"]) is not None:
                continue
            a = planned.get(ap["action_key"])
            if a is None:
                continue
            if ap["status"] == "APPROVED":
                edited = ap.get("edited_payload")
                if edited:
                    a.payload = edited if isinstance(edited, dict) else json.loads(edited)
                    a.amount = a.payload.get("estimatedTotal", a.amount)
                carry_out(a, "APPROVED", ap["id"], ap.get("decided_name") or ap.get("decided_by"))
            else:
                who = ap.get("decided_name") or ap.get("decided_by") or "system"
                record_not_done(a, ap["status"], ap["id"],
                                f"{ap['status'].title()} by {who}" + (f": {ap['decision_comment']}" if ap.get("decision_comment") else ""))
        if store.pending_of_run(rc.run_id):
            store.set_run(rc.run_id, status="WAITING_APPROVAL")
        return {}

    # ------------------------------------------------------------------ report
    def report(state: RunState) -> dict[str, Any]:
        facts = Facts.from_dict(state.get("facts"))
        if state.get("outcome") == "NOTHING_TO_DO" or facts.empty:
            store.set_run(rc.run_id, status="NOTHING_TO_DO", summary=facts.headline, finished_at=utcnow())
            store.step(rc.run_id, "report", "Nothing to do")
            return {"outcome": "NOTHING_TO_DO"}
        rows = store.db.query("SELECT mode, status, title, error FROM action WHERE run_id = %s ORDER BY id", (rc.run_id,))
        done = sum(1 for r in rows if r["status"] == "DONE")
        failed = [r for r in rows if r["status"] == "FAILED"]
        not_done = sum(1 for r in rows if r["status"] == "SKIPPED")
        proposal = state.get("proposal") or {}
        text = (proposal.get("summary") or facts.headline or "").strip()
        tally = f"{done} action(s) done, {not_done} not carried out (skipped, rejected or expired), {len(failed)} failed."
        store.set_run(rc.run_id, status="COMPLETED", summary=f"{text}\n\n{tally}".strip(), finished_at=utcnow(),
                      error="; ".join(f"{r['title']}: {r['error']}" for r in failed)[:1000] or None)
        store.step(rc.run_id, "report", "Run finished", tally)
        refresh_fingerprint()
        return {"outcome": "COMPLETED"}

    g = StateGraph(RunState)
    for name, fn in (("prepare", prepare), ("agent", agent), ("nudge", nudge), ("tools", tools), ("plan", plan),
                     ("execute_auto", execute_auto), ("request_approvals", request_approvals),
                     ("await_approval", await_approval), ("apply_decisions", apply_decisions), ("report", report)):
        g.add_node(name, in_step(name, fn))             # every HTTP call is tagged with the node that made it
    g.add_edge(START, "prepare")
    g.add_conditional_edges("prepare", lambda s: "report" if s.get("outcome") == "NOTHING_TO_DO" else "agent",
                            {"report": "report", "agent": "agent"})
    g.add_conditional_edges("agent", route_agent, {"tools": "tools", "nudge": "nudge", "plan": "plan"})
    g.add_edge("nudge", "agent")
    g.add_conditional_edges("tools", route_tools, {"plan": "plan", "agent": "agent"})
    g.add_edge("plan", "execute_auto")
    g.add_edge("execute_auto", "request_approvals")
    g.add_conditional_edges("request_approvals", route_pending, {"await_approval": "await_approval", "report": "report"})
    g.add_edge("await_approval", "apply_decisions")
    g.add_conditional_edges("apply_decisions", route_pending, {"await_approval": "await_approval", "report": "report"})
    g.add_edge("report", END)
    return g
