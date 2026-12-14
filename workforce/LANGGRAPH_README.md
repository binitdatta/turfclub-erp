# Understanding `build_graph()`, `RunState`, and `StateGraph` in Our Enterprise Agentic AI Workforce

## 1. The big picture

![Our LangGraph AI Workforce runtime execution architecture](LANGGRAPH_WORKFLOW.png)

Our Enterprise Agentic AI Workforce uses **Python, LangGraph, Anthropic Claude, Spring Boot ERP REST APIs, Keycloak, and MySQL** to operate digital employees such as **Rex — AI Stores Replenisher**.

At the center of this architecture is:

```python
def build_graph(rc: RunContext) -> StateGraph:
```

This function constructs a LangGraph workflow that coordinates an AI employee's activities from beginning to end.

It defines how the employee:

1. Prepares deterministic business facts from the ERP.
2. Investigates those facts using Claude and registered tools.
3. Produces a structured business proposal.
4. Applies deterministic business policies.
5. Executes permitted actions automatically.
6. Requests human approval when necessary.
7. Pauses and resumes work through MySQL checkpoints.
8. Records the final business outcome.

**The most important concept is that we have designed the business workflow in Python, while LangGraph provides the execution framework that runs it.**

---

## 2. What is `RunState`?

Our `graph.py` defines:

```python
class RunState(TypedDict, total=False):
    messages: Annotated[list[AnyMessage], add_messages]
    rounds: int
    facts: dict
    proposal: dict | None
    actions: list[dict]
    nudged: bool
    outcome: str
```

**`RunState` is our custom Python type definition. It is not supplied by LangGraph.**

We created it using Python's `TypedDict` mechanism. Its purpose is to define the structure of information that travels through our AI employee's workflow.

### Understanding each field

| Field | Data type | Business purpose |
|---|---|---|
| `messages` | List of messages | Conversation between Claude and the Workforce Engine |
| `rounds` | Integer | Tracks tool execution rounds |
| `facts` | Dictionary | Deterministic business information from the ERP |
| `proposal` | Dictionary or `None` | Structured proposal submitted by Claude |
| `actions` | List of dictionaries | Business actions produced by deterministic policy |
| `nudged` | Boolean | Whether Claude was reminded to submit its proposal |
| `outcome` | String | Final workflow outcome |

The declaration `total=False` means that all fields are optional in the `TypedDict` schema.

This is useful because the workflow gradually populates the state as it executes. At the beginning, it may contain only initial facts and messages. Later, it contains Claude's proposal and the planned actions.

### Is `RunState` a Python object?

Technically, `RunState` is a custom `TypedDict` type, rather than a conventional object class with its own instance attributes.

```python
state: RunState = {
    "rounds": 0,
    "facts": {},
    "nudged": False,
}

print(type(state))
```

The actual runtime type is:

```text
<class 'dict'>
```

**Therefore, `RunState` defines the expected structure, while the real workflow state is represented using Python dictionaries.**

---

## 3. What is `StateGraph`?

Our application imports:

```python
from langgraph.graph import StateGraph
```

Unlike `RunState`, **`StateGraph` is a class provided by the LangGraph library**.

When our `build_graph()` function executes:

```python
g = StateGraph(RunState)
```

Python creates a new instance of the LangGraph `StateGraph` builder.

| Component | Who provides it? | Responsibility |
|---|---|---|
| `RunState` | We do | Defines the workflow's state schema |
| `StateGraph` | LangGraph library | Provides the mechanism for constructing stateful graphs |
| `g` | Created by our Python code | The graph-builder instance |
| `CompiledStateGraph` | Created by LangGraph | The executable workflow object |

We are effectively telling LangGraph:

> Create a stateful workflow in which the data passed between execution nodes follows our custom `RunState` schema.

Importantly, `StateGraph(RunState)` **does not immediately start executing the employee**. It creates a graph builder, which we subsequently configure with nodes and edges.

---

## 4. How graph theory applies to our architecture

In mathematical graph theory, a graph consists of two fundamental components:

- **Vertices (nodes):** Represent entities or points in a graph.
- **Edges:** Represent connections between vertices.

For example, in an airline network, airports are vertices and flights connecting airports are edges. In a road network, intersections are vertices and roads are edges.

In our Enterprise AI Workforce:

- Python business functions become executable vertices.
- LangGraph edges establish the permitted control-flow paths.
- Conditional edges determine which path is taken based on the current workflow state.

### Simplified conceptual execution graph

![Our LangGraph Workflow Execution Flow](LANGGRAPH_EXECUTION_FLOW.png)

```mermaid
flowchart TD
    START([START]) --> PREP[prepare]
    PREP -->|Nothing to do| REPORT[report]
    PREP -->|Work to investigate| AGENT[agent - Claude]
    AGENT -->|Tool requests| TOOLS[tools]
    TOOLS -->|More investigation| AGENT
    AGENT -->|No tool request, first time| NUDGE[nudge]
    NUDGE --> AGENT
    AGENT -->|Proposal ready or post-nudge fallback| PLAN[plan - deterministic policy]
    TOOLS -->|submit_proposal received| PLAN
    PLAN --> AUTO[execute_auto]
    AUTO --> APPROVALS[request_approvals]
    APPROVALS -->|No pending approvals| REPORT
    APPROVALS -->|Pending approval| WAIT[await_approval - interrupt]
    WAIT -->|Resumed| DECIDE[apply_decisions]
    DECIDE -->|Still pending| WAIT
    DECIDE -->|All decided| REPORT
    REPORT --> END([END])
```

This is a **directed graph** because the connections specify which node may execute next.

It also contains cycles, such as `agent → tools → agent`, allowing Claude to make several investigations before submitting a proposal.

---

## 5. How our Python functions become LangGraph nodes

Inside `build_graph()`, we define functions such as:

```python
def prepare(state: RunState) -> dict[str, Any]:
    ...

def agent(state: RunState) -> dict[str, Any]:
    ...

def tools(state: RunState) -> dict[str, Any]:
    ...

def plan(state: RunState) -> dict[str, Any]:
    ...

def report(state: RunState) -> dict[str, Any]:
    ...
```

These are ordinary Python functions. When Python executes the surrounding `build_graph()` function, it creates callable function objects for these inner definitions. **It does not execute their business logic at that moment.**

The functions are then registered as nodes:

```python
g = StateGraph(RunState)

g.add_node("prepare", in_step("prepare", prepare))
g.add_node("agent", in_step("agent", agent))
g.add_node("tools", in_step("tools", tools))
g.add_node("plan", in_step("plan", plan))
```

Each `add_node()` associates a graph node name with an executable Python callable. Our `in_step()` wrapper additionally associates execution-context information with the function, allowing HTTP calls to be associated with the appropriate workflow step.

For example:

```python
g.add_node("prepare", in_step("prepare", prepare))
```

- `"prepare"` identifies the node within the graph.
- `prepare` refers to the Python function we wrote.
- `in_step(...)` provides our execution-tracking wrapper.
- LangGraph invokes the registered callable when execution reaches this node.

The Python code is **not copied or translated into a different programming language**. LangGraph retains executable Python callables and orchestrates their invocation.

---

## 6. How nodes are connected using edges

Our implementation includes:

```python
g.add_edge(START, "prepare")
```

This tells LangGraph that execution begins at `prepare`.

Another example:

```python
g.add_edge("plan", "execute_auto")
```

This establishes an unconditional transition. After `plan()` completes, the graph proceeds to `execute_auto()`.

But not every transition is unconditional:

```python
g.add_conditional_edges(
    "prepare",
    lambda s: (
        "report"
        if s.get("outcome") == "NOTHING_TO_DO"
        else "agent"
    ),
    {
        "report": "report",
        "agent": "agent",
    },
)
```

If `prepare()` determines that Rex has no actionable inventory requirements:

```text
prepare → report → END
```

If inventory replenishment is required:

```text
prepare → agent
```

**This is how our application combines deterministic Python decision-making with graph-based execution.**

---

## 7. How every node receives the workflow state

Our `plan()` node illustrates this well:

```python
def plan(state: RunState) -> dict[str, Any]:
    facts = Facts.from_dict(state["facts"])
    proposal = state.get("proposal")

    actions = e.plan(
        rc.tool_ctx,
        facts,
        proposal,
    )

    return {
        "actions": plain([
            a.to_dict() for a in actions
        ])
    }
```

When LangGraph invokes `plan()`, it supplies the current workflow state. The node extracts previously prepared ERP facts and the proposal submitted by Claude.

It calls our employee-specific deterministic planning function, `e.plan(...)`, and returns a dictionary containing planned actions.

LangGraph incorporates this returned dictionary into the managed workflow state.

**`RunState` defines the common data contract shared across graph nodes.**

### Special case: `messages`

Our schema declares:

```python
messages: Annotated[list[AnyMessage], add_messages]
```

The `add_messages` reducer tells LangGraph how to combine message updates. When the agent returns:

```python
return {"messages": [message]}
```

LangGraph merges the new message into existing message history using its message-aware reducer, rather than ordinarily replacing the entire list. Other fields without reducers generally use replacement semantics when updated.

---

## 8. Why the inner functions can access `rc`, `e`, and `store`

At the beginning of `build_graph()`:

```python
def build_graph(rc: RunContext) -> StateGraph:
    e, store, cfg = rc.employee, rc.store, rc.cfg
```

We then define:

```python
def plan(state: RunState) -> dict[str, Any]:
    facts = Facts.from_dict(state["facts"])

    actions = e.plan(
        rc.tool_ctx,
        facts,
        state.get("proposal"),
    )

    return {
        "actions": plain([
            a.to_dict() for a in actions
        ])
    }
```

Notice that `plan()` receives only one explicit argument, `state`, yet it can access values from the enclosing `build_graph()` scope, such as `e` and `rc`.

This Python mechanism is called a **closure**.

Our inner functions retain access to the run-specific dependencies needed when LangGraph invokes them later. That is why the same generic `build_graph()` implementation can work with multiple AI employees while using each employee's business logic and technical context.

---

## 9. Is `build_graph()` called once during application startup?

**No. In our implementation, `build_graph()` is invoked when the Engine executes a workflow.** It is not simply a one-time startup configuration routine.

The typical startup sequence is:

```text
Application Startup
       |
       v
Initialize Engine
       |
       v
Register AI Employees
       |
       v
Initialize Scheduler
       |
       v
Wait for Work
```

Later, an execution trigger initiates a run. The Engine constructs and compiles a graph for that invocation.

---

## 10. When exactly is a new graph created?

Our Workforce Engine supports three ways of starting an employee:

| Trigger | What causes it? | New graph created? |
|---|---|---|
| Manual | We click **Run Now** | Yes, when the run is invoked |
| Scheduled | APScheduler reaches the employee's configured time | Yes, when the run is invoked |
| Watch | Polling detects a changed actionable ERP worklist | Yes, when the run is invoked |

```text
Manual Run Now / Scheduled Job / Watch Trigger
                      |
                      v
                Engine.start()
                      |
                      v
          Create Run ID and Thread ID
                      |
                      v
              Create RunContext
                      |
                      v
               build_graph(rc)
                      |
                      v
          StateGraph(RunState)
                      |
                      v
        Register Functions as Nodes
                      |
                      v
          Register Graph Edges
                      |
                      v
       compile(checkpointer=saver)
                      |
                      v
             Execute LangGraph
```

**Qualification:** If a new run is rejected before invocation, for example because the employee is already busy, no new graph needs to be constructed.

---

## 11. What happens when the graph is compiled?

Our Engine uses the equivalent of:

```python
graph = build_graph(rc).compile(
    checkpointer=saver
)
```

This has two operations:

1. `build_graph(rc)` creates and returns a configured `StateGraph` builder containing the registered nodes and transitions.
2. `.compile(checkpointer=saver)` compiles the graph into an executable object.

The checkpointer provides durable workflow-state persistence in MySQL. This allows the Engine to invoke the compiled graph and LangGraph to save execution state at checkpoint boundaries.

- `StateGraph` is the graph-building abstraction.
- `CompiledStateGraph` is the executable graph representation.
- `RunState` defines the execution-state schema.

These are three distinct concepts.

---

## 12. What happens when Rex needs human approval?

Consider this example. Rex investigates an inventory shortage and proposes a purchase requisition valued at **$1,250**. Assume our automatic execution limit is **$750**.

The deterministic `plan()` function determines that human approval is required. The graph follows the approval path:

```text
plan()
   |
   v
execute_auto()
   |
   v
request_approvals()
   |
   v
await_approval()
   |
   v
LangGraph interrupt
   |
   v
Checkpoint saved in MySQL
```

The workflow is paused. It does not need to remain continuously executing in memory while waiting for the buyer.

### Later, the Procurement Buyer approves

The Engine calls `Engine.resume(...)` and reconstructs a run-specific graph:

```python
build_graph(rc).compile(
    checkpointer=saver
)
```

However, it uses the **existing LangGraph thread ID** associated with the paused run. LangGraph retrieves the saved execution state and continues the workflow.

```text
apply_decisions()
      |
      v
Approved ERP execution
      |
      v
report()
      |
      v
END
```

**A new executable graph object is created during resumption, but this does not create a new business run.** The original run ID, thread ID, approvals, and saved workflow state still belong to the same execution.

---

## 13. Does rebuilding the graph mean Rex starts from the beginning?

**No, not when we correctly resume a checkpointed run.**

Think of an employee working on a purchasing file. The employee investigates, prepares a requisition, submits it for approval, and leaves the office. When approval arrives the next day, the employee opens the saved case file and continues rather than repeating the investigation.

Our architecture works similarly:

- The Python graph definition is reconstructed.
- The saved LangGraph state is retrieved.
- Execution continues from the appropriate checkpoint.

This separation makes our workflow capable of surviving pauses and process restarts.

---

## 14. Are all AI employees using the same LangGraph design?

**Yes. Our implementation uses the same generic `build_graph()` function to construct the common workflow structure for registered AI employees.** Each execution receives its own `RunContext`.

For example:

```python
rc.employee
rc.store
rc.cfg
rc.model
rc.tool_ctx
rc.exec_ctx
rc.run_id
```

Employee-specific behavior comes from functions and configuration such as:

```python
e.prepare(...)
e.plan(...)
e.execute(...)
e.toolbox.list()
e.prompt
e.proposal_schema
```

Rex can use the same general LangGraph architecture as another employee while having different business responsibilities.

The graph supplies a standardized process:

```text
Prepare
   |
Investigate
   |
Propose
   |
Validate Policy
   |
Execute or Request Approval
   |
Report
```

The employee-specific Python implementation determines what those steps actually do.

This separates a reusable execution framework from business-domain specialization.

---

## 15. Consolidated terminology reference

| Term | What it means in our architecture |
|---|---|
| `RunState` | Our custom `TypedDict` defining the state schema |
| `StateGraph` | LangGraph-provided Python graph-builder class |
| `g` | An instance of `StateGraph` |
| `RunContext` | Our custom dataclass containing run-specific dependencies |
| `build_graph()` | Our function that constructs the workflow graph |
| `add_node()` | Registers an executable Python callable |
| `add_edge()` | Adds an unconditional transition |
| `add_conditional_edges()` | Adds state-dependent routing |
| `START` | LangGraph's entry-point marker |
| `END` | LangGraph's terminal marker |
| `compile()` | Creates an executable graph from the builder |
| `CompiledStateGraph` | LangGraph's executable graph object |
| `state` | The runtime workflow-state dictionary |
| `add_messages` | Reducer that manages conversation message updates |
| `interrupt()` | Pauses workflow execution for external intervention |
| Checkpointer | Persists and restores workflow execution state |
| Thread ID | Identifies the checkpointed execution history |
| Run ID | Identifies the Workforce business execution record |
| Closure | Python mechanism allowing inner nodes to access enclosing run context |

---

## 16. The complete architectural understanding

Here is how we can explain our implementation to an audience learning Enterprise Agentic AI:

> Our Enterprise AI Workforce uses LangGraph to execute AI employee business processes as directed, stateful workflows.
>
> We define a custom Python `RunState` schema to represent the information that must flow through the workflow, including ERP facts, Claude conversation messages, AI-generated proposals, policy-approved actions, and execution outcomes.
>
> LangGraph provides the `StateGraph` class, which allows us to register ordinary Python functions as executable nodes and connect them through fixed and conditional edges.
>
> Whenever an AI employee is started manually, according to a schedule, or because its ERP worklist changed, our Workforce Engine calls our `build_graph()` function. The function constructs a graph for that particular run, and LangGraph compiles it into an executable workflow.
>
> As execution progresses, LangGraph invokes the Python node functions, updates the managed workflow state, and follows the defined edges.
>
> When a business action requires human approval, execution can be interrupted and its state checkpointed in MySQL. Later, our Engine can reconstruct the executable graph, restore the saved state using the same thread ID, and resume the existing business workflow.
>
> Claude provides reasoning and structured proposals, but deterministic Python code controls business policies, permitted ERP actions, and human approval requirements.

**The central architectural insight:** We designed the state schema, business functions, workflow transitions, and governance rules. LangGraph supplies the framework that transforms those definitions into a stateful, executable, and checkpoint-capable business workflow.

That is the relationship between **our Python implementation, mathematical graph theory, and LangGraph's runtime execution model**.
