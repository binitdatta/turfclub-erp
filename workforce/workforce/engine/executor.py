"""Runs one read-tool call of an AI employee: argument check, the API call as its service account, and shaping the result
for the model (the same truncation rules as TurfBot, so a large result never blows the context window)."""
from __future__ import annotations

import inspect
import json
import logging
import time
from dataclasses import dataclass
from typing import Any

from ..platform.api import ApiError
from ..platform.tools import ToolContext, ToolInputError, ToolSpec

log = logging.getLogger(__name__)


"""
=============================================================================
FUNCTIONAL AND TECHNICAL DOCUMENTATION
Module: workforce/engine/executor.py
Component: Enterprise AI Workforce - Tool Execution Engine
Purpose: Validate, Execute, Monitor, and Shape AI Tool Results
=============================================================================

1. MODULE PURPOSE
-----------------------------------------------------------------------------
The executor.py module provides the shared execution mechanism used
when an AI employee requests a registered business investigation tool.

Enterprise AI employees such as Rex use Anthropic Claude to reason
about business conditions and request relevant information from
enterprise applications.

For example, Claude may request:

    stock_on_hand
    item_details
    price_history
    open_requisitions
    upcoming_race_meetings
    upcoming_club_events

However, Claude does not directly execute Python functions or
receive unrestricted access to enterprise REST APIs.

Instead, the Workforce Engine receives a structured tool-use request
and delegates its execution to run_tool().

This module performs five primary responsibilities:

    1. Validate the requested tool against the allowed tool registry.

    2. Validate supplied argument names.

    3. Execute the registered Python tool using ToolContext.

    4. Convert failures into structured, model-readable outcomes.

    5. Shape large ERP responses so they do not overwhelm
       the LLM's context window.

It also captures:

    - Tool execution status.
    - Input arguments.
    - ERP module identifier.
    - Number of returned business records.
    - Execution duration.
    - Model-visible result text.
    - Audit-oriented result data.
    - Error information.
    - Truncation indicators.

IMPORTANT ARCHITECTURAL DISTINCTION:

    executor.py is a shared Workforce Engine component.

    It is not specific to Rex.

    Other registered AI employees can use the same execution
    mechanism with their own approved tool registries.

    The module does not decide which business action to take.

    It executes permitted tool calls and returns their results.


2. POSITION IN THE ENTERPRISE AGENTIC AI ARCHITECTURE
-----------------------------------------------------------------------------
The conceptual processing flow is:

    Enterprise AI Employee
             |
             v
    LangGraph Workforce Orchestration
             |
             v
    Anthropic Claude Messages API
             |
             v
    Claude Requests Tool Execution
             |
             v
    Structured Tool-Use Request
             |
             v
    engine/executor.py
             |
             v
    run_tool(call, allowed, ctx)
             |
             +--------------------------------+
             |                                |
             v                                v
    Validate Tool Name              Validate Arguments
             |                                |
             +---------------+----------------+
                             |
                             v
                   Registered ToolSpec
                             |
                             v
                    Execute spec.fn()
                             |
                             v
                 ToolContext / ERP Client
                             |
                             v
                  Keycloak OAuth Token
                             |
                             v
                Spring Boot ERP REST API
                             |
                             v
                     ERP Response Data
                             |
                             v
                     count_rows()
                             |
                             v
                  shape_for_model()
                             |
                             v
                     ToolOutcome
                             |
                +------------+------------+
                |                         |
                v                         v
         model_text                stored_json
                |                         |
                v                         v
        Returned to Model         Available to Engine
                                  for Audit Handling
                |
                v
        Claude Continues Reasoning

IMPORTANT:

    This is a conceptual architecture.

    The actual token acquisition and authentication
    implementation resides in the shared Platform layer.

    executor.py invokes the Python tool with an existing
    ToolContext; it does not directly acquire OAuth tokens.


3. PYTHON IMPORTS AND TECHNICAL DEPENDENCIES
-----------------------------------------------------------------------------
The module imports:

    from __future__ import annotations

    import inspect
    import json
    import logging
    import time

    from dataclasses import dataclass
    from typing import Any

    from ..platform.api import ApiError

    from ..platform.tools import (
        ToolContext,
        ToolInputError,
        ToolSpec
    )

KEY DEPENDENCIES:

    inspect:

        Used to examine the Python function signature
        and identify unexpected argument names.

    json:

        Used to serialize ERP response objects into
        JSON strings for model consumption and audit handling.

    logging:

        Used to record unauthorized tool requests and
        unexpected tool execution failures.

    time:

        Provides monotonic timing for measuring
        the duration of a tool invocation.

    dataclass:

        Simplifies the declaration of structured
        ToolOutcome objects.

    Any:

        Allows the module to work with different
        JSON-compatible result structures.

    ApiError:

        Represents failures raised by the shared
        ERP API client.

    ToolInputError:

        Represents validation errors raised by
        the shared tool infrastructure.

    ToolSpec:

        Describes a registered business tool.

    ToolContext:

        Supplies the runtime context used by
        registered tools to access ERP services.


4. MODULE LOGGER
-----------------------------------------------------------------------------
The module declares:

    log = logging.getLogger(__name__)

This obtains a logger associated with executor.py.

The logger is used when:

    - An AI employee requests a tool that is not allowed.
    - A registered tool raises an unexpected exception.

EXAMPLES OF LOGGING BEHAVIOR:

    log.warning(...)

        Records an unauthorized or unknown tool request.

    log.exception(...)

        Records an unexpected failure and its traceback.

IMPORTANT:

    Logging does not itself authorize or deny execution.

    Authorization against the allowed registry is
    explicitly performed by run_tool().


=============================================================================
COMPONENT 1: ToolOutcome
=============================================================================

5. PURPOSE OF THE ToolOutcome DATACLASS
-----------------------------------------------------------------------------
ToolOutcome is the structured result produced by run_tool().

Its declaration uses:

    @dataclass

    class ToolOutcome:
        ...

A dataclass automatically supplies standard object
initialization and representation behavior.

Each ToolOutcome captures the result of one tool-use request.

FIELDS:

    tool_use_id: str

        Identifier associated with the model's
        original tool-use request.

    name: str

        Name of the requested tool.

    module: str

        ERP module declared in ToolSpec,
        or UNKNOWN when the tool is not registered.

    arguments: dict[str, Any]

        Arguments submitted with the request.

    status: str

        Execution result classification.

        Supported values produced by run_tool():

            OK
            DENIED
            ERROR

    rows: int | None

        Estimated number of business records
        in the result.

    model_text: str

        Text returned for model consumption.

        May contain JSON, a truncation notice,
        or a human-readable error message.

    stored_json: str | None

        Serialized result prepared for
        downstream storage or auditing.

    error: str | None

        Error information, when applicable.

    duration_ms: int

        Elapsed processing duration in milliseconds.

    truncated: bool

        Indicates whether the model-visible result
        was truncated.

        Defaults to False.

IMPORTANT:

    The dataclass represents execution metadata
    and results.

    It does not independently save audit records.

    Persistence is the responsibility of the
    surrounding Workforce Engine.


6. EXAMPLE ToolOutcome
-----------------------------------------------------------------------------
Assume Claude requests:

    stock_on_hand

with arguments:

    {
        "item": "HORSE-FEED"
    }

A successful result may conceptually resemble:

    ToolOutcome(
        tool_use_id="toolu_001",
        name="stock_on_hand",
        module="INVENTORY",
        arguments={"item": "HORSE-FEED"},
        status="OK",
        rows=2,
        model_text='[{"sku":"HORSE-FEED-001"}]',
        stored_json='[{"sku":"HORSE-FEED-001"}]',
        error=None,
        duration_ms=85,
        truncated=False
    )

The example duration is illustrative.

Actual execution times depend on the registered
function and any downstream ERP requests.


=============================================================================
COMPONENT 2: _dumps(value)
=============================================================================

7. PURPOSE OF JSON SERIALIZATION
-----------------------------------------------------------------------------
The _dumps() helper converts Python objects
into compact JSON text.

FUNCTION SIGNATURE:

    def _dumps(value: Any) -> str

The implementation uses:

    json.dumps(
        value,
        ensure_ascii=False,
        default=str,
        separators=(",", ":")
    )

PARAMETER EXPLANATION:

    ensure_ascii=False

        Preserves Unicode characters directly.

        For example, international supplier names
        can remain readable in the serialized result.

    default=str

        Converts objects not directly supported
        by the standard JSON encoder into strings.

        This can support values such as:

            Decimal
            date
            datetime

    separators=(",", ":")

        Removes unnecessary spaces from JSON output.

        This produces more compact strings.

EXAMPLE CALL:

    _dumps({
        "sku": "HORSE-FEED-001",
        "quantity": 25,
        "unitCost": 18.5
    })

RETURNS:

    '{"sku":"HORSE-FEED-001","quantity":25,"unitCost":18.5}'

BUSINESS PURPOSE:

    Serialize ERP tool results into a compact
    representation suitable for LLM interaction.

IMPORTANT:

    Compact JSON reduces avoidable text overhead.

    It does not guarantee that a large response
    will fit within the model's context limits.

    That responsibility is addressed separately
    by shape_for_model().


=============================================================================
COMPONENT 3: count_rows(result)
=============================================================================

8. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
count_rows() estimates the number of business
records represented by a tool result.

FUNCTION SIGNATURE:

    def count_rows(result: Any) -> int

The function supports:

    - Lists.
    - Dictionaries.
    - Scalar values.
    - None.

Its purpose is to provide a useful record count
for reporting and result-shaping metadata.


9. ROW COUNTING RULES
-----------------------------------------------------------------------------
CASE A - LIST RESULT

    if isinstance(result, list):
        return len(result)

EXAMPLE:

    count_rows([
        {"sku": "ITEM-001"},
        {"sku": "ITEM-002"},
        {"sku": "ITEM-003"}
    ])

RETURNS:

    3


CASE B - DICTIONARY CONTAINING LISTS OF DICTIONARIES

    The function examines dictionary values
    that are nonempty lists whose first
    element is a dictionary.

EXAMPLE:

    result = {
        "sku": "HORSE-FEED-001",
        "purchases": [
            {"unitPrice": 18.50},
            {"unitPrice": 18.75}
        ]
    }

    count_rows(result)

RETURNS:

    2

If multiple qualifying lists exist, the function
returns the length of the largest one.

It does not add their lengths together.


CASE C - DICTIONARY WITHOUT QUALIFYING LISTS

    The function checks:

        result.get("found") is False

    If this is true, it returns zero.

    Otherwise, it returns one.

EXAMPLES:

    count_rows({"found": False})

        0

    count_rows({"sku": "HORSE-FEED-001"})

        1


CASE D - None

    count_rows(None)

RETURNS:

    0


CASE E - SCALAR RESULT

    count_rows("SUCCESS")

RETURNS:

    1

IMPORTANT:

    count_rows() is a record-count estimator.

    It does not recursively count every nested
    business object.

    An empty dictionary returns one, while
    an empty list returns zero.

    Its result should not be interpreted as
    an authoritative ERP record count.


=============================================================================
COMPONENT 4: _cut(value, max_rows)
=============================================================================

10. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
_cut() recursively limits the number of entries
retained in lists found within a tool result.

FUNCTION SIGNATURE:

    def _cut(
        value: Any,
        max_rows: int
    ) -> tuple[Any, bool]

RETURN VALUE:

    First element:

        Shaped Python value.

    Second element:

        Boolean indicating whether any list
        entries were removed.

The helper handles lists, dictionaries,
and scalar values.


11. RECURSIVE TRUNCATION BEHAVIOR
-----------------------------------------------------------------------------
CASE A - LIST

    When the input is a list, only the first
    max_rows elements are processed.

EXAMPLE:

    _cut([1, 2, 3, 4, 5], 3)

RETURNS:

    ([1, 2, 3], True)

The True value indicates that data was removed.


CASE B - DICTIONARY

    Each dictionary value is processed recursively.

EXAMPLE:

    result = {
        "items": [1, 2, 3, 4],
        "suppliers": ["A", "B", "C"]
    }

    _cut(result, 2)

RETURNS:

    (
        {
            "items": [1, 2],
            "suppliers": ["A", "B"]
        },
        True
    )


CASE C - SCALAR

    Scalar values are returned unchanged.

EXAMPLE:

    _cut(125.50, 3)

RETURNS:

    (125.50, False)

IMPORTANT:

    The row limit applies independently to every
    list encountered in the retained structure.

    It is not a global maximum number of records.

    Dictionary keys are retained.

    Long scalar strings are not shortened by _cut().


=============================================================================
COMPONENT 5: shape_for_model()
=============================================================================

12. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
shape_for_model() controls how much ERP response
data is included in the model-visible tool result.

FUNCTION SIGNATURE:

    def shape_for_model(
        result: Any,
        max_rows: int,
        max_chars: int
    ) -> tuple[str, bool]

INPUT PARAMETERS:

    result:

        Original Python result returned by
        the registered business tool.

    max_rows:

        Initial maximum number of entries
        permitted in each list.

    max_chars:

        Maximum preferred character count
        for serialized model-visible data.

RETURN VALUES:

    First element:

        Model-visible text.

    Second element:

        Whether truncation occurred.

BUSINESS PURPOSE:

    Prevent large ERP responses from consuming
    excessive LLM context capacity.

This is particularly important for:

    - Inventory reports containing many items.
    - Large supplier lists.
    - Purchase order history.
    - Detailed requisition results.
    - Large racing or hospitality datasets.


13. MODEL RESULT-SHAPING ALGORITHM
-----------------------------------------------------------------------------
The function performs the following operations.

STEP 1 - ESTIMATE THE RECORD COUNT

    total = count_rows(result)

This value is used when generating
truncation metadata.


STEP 2 - INITIALIZE THE ROW LIMIT

    rows = max_rows


STEP 3 - RECURSIVELY SHAPE THE RESPONSE

    shaped, cut = _cut(result, rows)

This limits each list to the current row cap.


STEP 4 - ADD TRUNCATION METADATA

    If list entries were removed, the function
    wraps the shaped result in:

        {
            "truncated": True,
            "rowCount": total,
            "note": "...",
            "data": shaped
        }

The metadata tells Claude that the result
contains only a subset of the original data.


STEP 5 - SERIALIZE THE RESPONSE

    text = _dumps(shaped)


STEP 6 - CHECK CHARACTER LENGTH

    If the text exceeds max_chars and rows > 5,
    the row limit is reduced:

        rows = max(rows // 2, 5)

The shaping operation then repeats.

The purpose is to reduce list contents until
the serialized result is smaller.


STEP 7 - APPLY FINAL CHARACTER CUTOFF

    If the serialized result still exceeds
    max_chars, the function returns:

        text[:max_chars]

    followed by:

        " ...[cut: the result is too large; "
        "use a narrower lookup]"

This allows the tool executor to return a
bounded preview with a warning.

IMPORTANT:

    The final character cutoff may produce text
    that is no longer valid JSON.

    The resulting string remains readable by
    the model but is not guaranteed to be
    parseable as a complete JSON document.


14. EXAMPLE - MODEL RESULT TRUNCATION
-----------------------------------------------------------------------------
Assume an ERP tool returns 500 inventory records.

Configuration:

    TOOL_RESULT_MAX_ROWS = 50

    TOOL_RESULT_MAX_CHARS = 12000

The initial shaping operation retains at most
50 entries from each list.

A model-visible result may resemble:

    {
        "truncated": true,
        "rowCount": 500,
        "note": "Only the first 50 rows of each list are included.",
        "data": [
            {"sku": "ITEM-001"},
            {"sku": "ITEM-002"}
        ]
    }

The example shows only two illustrative records.

The actual shaped result may contain up to
50 entries per list.

If the serialized response still exceeds
the character limit, the executor attempts
smaller row limits.

For example:

    50 -> 25 -> 12 -> 6 -> 5

If the text remains too long at five rows,
the final character cutoff is applied.

IMPORTANT TECHNICAL LIMITATIONS:

    - Reducing rows may not sufficiently shrink
      unusually large individual records.

    - The final returned text can exceed max_chars
      by the length of the appended warning.

    - max_chars limits characters, not tokens.

    - Large dictionary structures or long scalar
      strings can still require character cutting.

    - The helper does not preserve or prioritize
      particular business fields when truncating.

    - rowCount is based on count_rows(), which
      provides an estimate rather than a full
      recursive record count.


=============================================================================
COMPONENT 6: run_tool()
=============================================================================

15. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
run_tool() is the central orchestration function
in executor.py.

FUNCTION SIGNATURE:

    def run_tool(
        call: dict[str, Any],
        allowed: dict[str, ToolSpec],
        ctx: ToolContext
    ) -> ToolOutcome

It receives a structured tool-use request,
validates the request against the employee's
allowed tools, invokes the registered function,
and returns a ToolOutcome.

INPUT PARAMETER ONE - call

    A dictionary describing the tool request.

    Expected properties include:

        name
        args
        id

INPUT PARAMETER TWO - allowed

    A dictionary mapping permitted tool names
    to their ToolSpec definitions.

INPUT PARAMETER THREE - ctx

    ToolContext associated with the active
    AI employee and execution.

    The context is passed to the registered
    tool function.

RETURN TYPE:

    ToolOutcome

Every normal return path produces a ToolOutcome
with execution status and relevant metadata.


16. STEP ONE - EXTRACT TOOL REQUEST INFORMATION
-----------------------------------------------------------------------------
The function begins with:

    name = call.get("name") or ""

    args = call.get("args") or {}

    tool_use_id = call.get("id") or ""

    spec = allowed.get(name)

These statements extract:

    - Requested tool name.
    - Submitted arguments.
    - Model tool-use identifier.
    - Registered ToolSpec.

EXAMPLE INPUT:

    {
        "id": "toolu_001",
        "name": "stock_on_hand",
        "args": {
            "item": "HORSE-FEED"
        }
    }

RESULT:

    name:
        "stock_on_hand"

    args:
        {"item": "HORSE-FEED"}

    tool_use_id:
        "toolu_001"

    spec:
        Registered ToolSpec, if permitted.

IMPORTANT:

    The allowed registry is the first execution
    boundary enforced by this function.

    A tool outside that registry is not executed.


17. STEP TWO - START EXECUTION TIMING
-----------------------------------------------------------------------------
The function executes:

    started = time.monotonic()

time.monotonic() provides a clock suitable
for measuring elapsed time.

Unlike wall-clock timestamps, a monotonic clock
does not move backward because of system clock
adjustments.

BUSINESS PURPOSE:

    Measure the processing time associated
    with a tool invocation.

The resulting duration is included
in the ToolOutcome.

This can support:

    - Operational performance monitoring.
    - Investigation of slow ERP calls.
    - Tool execution reporting.
    - Troubleshooting.

IMPORTANT:

    The duration includes processing performed
    after started, up to outcome creation.

    For successful calls, this includes tool
    execution and result shaping.

    It is not exclusively the HTTP response time.


18. STEP THREE - CENTRALIZE OUTCOME CREATION
-----------------------------------------------------------------------------
The function defines a nested helper:

    def outcome(
        status,
        text,
        rows=None,
        stored=None,
        error=None,
        truncated=False
    ):
        ...

This helper constructs a ToolOutcome using
the shared information associated with
the current tool request.

It captures:

    tool_use_id
    name
    module
    arguments
    status
    rows
    model_text
    stored_json
    error
    duration_ms
    truncated

MODULE SELECTION:

    spec.module if spec else "UNKNOWN"

When a valid ToolSpec exists, its declared
ERP module is used.

Otherwise:

    "UNKNOWN"

DURATION CALCULATION:

    int(
        (time.monotonic() - started) * 1000
    )

This converts elapsed seconds into milliseconds.

The nested helper avoids repeating the complete
ToolOutcome constructor for every success
and failure path.


19. STEP FOUR - DENY UNREGISTERED TOOLS
-----------------------------------------------------------------------------
The function checks:

    if spec is None:

If Claude requests a tool that is not present
in the allowed registry, execution is denied.

The function logs a warning:

    log.warning(
        "DENIED unknown tool %s for %s",
        name,
        ctx.employee_code
    )

It then returns a DENIED ToolOutcome.

MODEL-VISIBLE RESPONSE:

    "'<tool_name>' is not one of your tools."

ERROR INFORMATION:

    "not a tool of this employee"

BUSINESS EXAMPLE:

    Rex is authorized to investigate inventory
    and create governed requisitions through
    its separate execution hook.

    Suppose Claude requests an unregistered tool:

        delete_purchase_order

    If the tool is absent from allowed:

        status = "DENIED"

    The requested function is not executed.

SECURITY SIGNIFICANCE:

    An LLM cannot successfully invoke arbitrary
    Python functions through run_tool() merely
    by inventing a function name.

IMPORTANT:

    This is a tool-registry authorization boundary.

    It does not replace Keycloak authentication
    or REST API resource-server authorization.


20. STEP FIVE - VALIDATE ARGUMENT NAMES
-----------------------------------------------------------------------------
For a registered tool, the function executes:

    params = inspect.signature(spec.fn).parameters

    unknown = [
        k for k in args
        if k not in params
    ]

inspect.signature() examines the Python
function's declared parameters.

The function then identifies argument names
that do not exist in the function signature.

EXAMPLE:

    Registered tool:

        stock_on_hand(ctx, item)

    Submitted arguments:

        {
            "item": "HORSE-FEED",
            "unexpected": True
        }

    Unknown argument:

        "unexpected"

RESULT:

    status = "ERROR"

MODEL-VISIBLE RESPONSE:

    Unknown argument(s) ...;
    allowed: ...

The error identifies invalid parameter names
and includes the registered schema property names
from spec.properties.

IMPORTANT LIMITATIONS:

    This check validates argument names only.

    It does not independently validate:

        - Required arguments.
        - JSON schema types.
        - Numeric ranges.
        - Business identifiers.
        - Field values.

    Those checks may occur through Python
    invocation or the registered tool functions.

    Because the check uses the Python signature,
    a submitted argument named ctx is not
    classified as unknown when the function
    declares a ctx parameter.

    Passing ctx in args may subsequently cause
    a TypeError because ctx is already supplied
    positionally by run_tool().


21. STEP SIX - EXECUTE THE REGISTERED FUNCTION
-----------------------------------------------------------------------------
After the name and argument checks pass,
the executor invokes:

    result = spec.fn(ctx, **args)

This is the central execution statement.

PYTHON EXPLANATION:

    spec.fn

        Reference to the registered Python
        business tool function.

    ctx

        ToolContext supplied as the first argument.

    **args

        Expands the argument dictionary into
        keyword arguments.

EXAMPLE:

    args = {
        "item": "HORSE-FEED"
    }

    spec.fn(ctx, **args)

is equivalent to:

    stock_on_hand(
        ctx,
        item="HORSE-FEED"
    )

The registered function then performs its
business-specific processing.

For Rex's stock_on_hand tool, that includes:

    ctx.get("INVENTORY", "/stock")

The tool filters the ERP response and
returns the matching inventory records.

IMPORTANT:

    The registered tool performs the ERP call.

    executor.py does not hardcode ERP endpoint
    names for individual employee tools.

    This makes the executor reusable across
    multiple enterprise AI employees.


22. STEP SEVEN - HANDLE EXPECTED INPUT ERRORS
-----------------------------------------------------------------------------
The executor catches:

    except ToolInputError as e:

This handles validation failures raised
by the shared tool infrastructure.

MODEL-VISIBLE RESPONSE:

    "Invalid input: ..."

OUTCOME:

    status = "ERROR"

BUSINESS EXAMPLE:

    Claude requests item_details using
    an invalid item identifier.

    The shared argument conversion helper
    raises ToolInputError.

    The executor returns a structured error
    instead of allowing the exception to
    terminate the orchestration loop.

IMPORTANT:

    The exception is converted into an error
    result that the surrounding Engine can
    return to the model.


23. STEP EIGHT - HANDLE ERP API ERRORS
-----------------------------------------------------------------------------
The executor catches:

    except ApiError as e:

This handles failures raised by the
shared Platform ERP API client.

POSSIBLE FAILURE CONDITIONS:

    - ERP endpoint returns an error.
    - API access is denied.
    - Requested ERP resource is unavailable.
    - Downstream ERP business validation fails.

The precise causes depend on the ApiError
implementation and API behavior.

MODEL-VISIBLE RESPONSE:

    "The lookup failed: ..."

OUTCOME:

    status = "ERROR"

BUSINESS SIGNIFICANCE:

    An ERP failure does not automatically
    become a successful AI tool result.

    The model receives a failure message.

IMPORTANT:

    The message may include information from
    the ApiError string representation.

    The executor does not independently redact
    sensitive details from that message.


24. STEP NINE - HANDLE ARGUMENT INVOCATION ERRORS
-----------------------------------------------------------------------------
The executor catches:

    except TypeError as e:

This handles Python argument invocation errors.

EXAMPLE:

    Registered function:

        item_details(ctx, item_id)

    Submitted arguments:

        {}

    Python invocation:

        item_details(ctx)

    Result:

        TypeError due to the missing item_id.

MODEL-VISIBLE RESPONSE:

    "Invalid arguments for item_details: ..."

OUTCOME:

    status = "ERROR"

IMPORTANT:

    This catch can also receive other TypeError
    exceptions raised during tool execution.

    It is not limited exclusively to missing
    or incorrectly named arguments.


25. STEP TEN - HANDLE UNEXPECTED FAILURES
-----------------------------------------------------------------------------
The executor includes:

    except Exception as e:  # noqa: BLE001

This captures unexpected tool execution
exceptions not handled by earlier branches.

The function logs the failure using:

    log.exception("Tool %s failed", name)

MODEL-VISIBLE RESPONSE:

    "The lookup failed with an internal error
     (<exception class>)."

AUDIT ERROR INFORMATION:

    repr(e)[:900]

The exception representation is limited
to its first 900 characters.

BUSINESS PURPOSE:

    Prevent one failing investigation tool
    from automatically propagating an
    unhandled exception through this function.

IMPORTANT:

    The model receives the exception class name,
    not the complete Python traceback.

    The traceback is recorded through logging.

    The returned outcome retains a shortened
    exception representation for error reporting.

    This catch covers errors raised during
    spec.fn() invocation.

    Errors occurring later during result
    serialization and shaping are outside
    this particular try/except block.


=============================================================================
COMPONENT 7: SUCCESSFUL RESULT PROCESSING
=============================================================================

26. STEP ELEVEN - SHAPE THE ERP RESULT
-----------------------------------------------------------------------------
After successful tool execution, run_tool() calls:

    text, truncated = shape_for_model(
        result,
        ctx.cfg.TOOL_RESULT_MAX_ROWS,
        ctx.cfg.TOOL_RESULT_MAX_CHARS
    )

CONFIGURATION VALUES:

    TOOL_RESULT_MAX_ROWS

        Initial per-list row limit for
        model-visible results.

    TOOL_RESULT_MAX_CHARS

        Preferred maximum character length
        of model-visible results.

The helper may return:

    - Complete serialized JSON.
    - Row-truncated JSON with metadata.
    - Character-cut text with a warning.

BUSINESS PURPOSE:

    Control the amount of ERP data returned
    to the LLM.

    Large ERP responses should not consume
    the entire context window needed for
    continued reasoning.


27. STEP TWELVE - PREPARE THE STORED RESULT
-----------------------------------------------------------------------------
The executor serializes the original result:

    stored = _dumps(result)

This is separate from the model-visible
shaped result.

The distinction is:

    model_text:

        Potentially shortened representation
        returned for model consumption.

    stored_json:

        Serialized result prepared for
        downstream storage and auditing.

EXAMPLE:

    ERP returns 200 inventory records.

    model_text may contain only the first
    25 records with truncation metadata.

    stored_json initially contains all
    200 records.

However, the stored result has its own
character limit.


28. STEP THIRTEEN - LIMIT STORED AUDIT DATA
-----------------------------------------------------------------------------
The executor checks:

    if len(stored) > ctx.cfg.STORED_RESULT_MAX_CHARS:

When the serialized original result exceeds
the configured storage limit, the function
replaces it with:

    {
        "truncated": True,
        "note": "result too large to keep",
        "preview": text
    }

The preview contains the model-visible text.

IMPORTANT TECHNICAL DISTINCTION:

    The original complete result is not retained
    in stored_json when this limit is exceeded.

    Therefore, stored_json is not guaranteed
    to contain the complete ERP response.

    It may contain only a truncation marker
    and preview.

    The module does not independently persist
    the result to a database.

    The surrounding Engine determines whether
    and how ToolOutcome information is stored.

ADDITIONAL CONSIDERATION:

    The replacement preview is not separately
    checked against STORED_RESULT_MAX_CHARS
    after being serialized.

    Therefore, the final stored_json string
    can exceed the configured storage limit.


29. STEP FOURTEEN - RETURN SUCCESSFUL ToolOutcome
-----------------------------------------------------------------------------
The final successful return is equivalent to:

    outcome(
        "OK",
        text,
        rows=count_rows(result),
        stored=stored,
        truncated=truncated
    )

The returned object contains:

    status:
        OK

    model_text:
        Shaped result text.

    rows:
        Estimated number of records in the
        original result.

    stored_json:
        Serialized result or stored preview.

    truncated:
        Indicates whether model-visible
        result shaping removed data.

    duration_ms:
        Elapsed processing duration.

IMPORTANT:

    truncated reflects model_text shaping.

    It does not separately indicate whether
    stored_json was replaced because of
    STORED_RESULT_MAX_CHARS.


30. EXAMPLE FUNCTION CALL - SUCCESS
-----------------------------------------------------------------------------
Assume allowed contains Rex's registered
stock_on_hand ToolSpec.

INPUT:

    call = {
        "id": "toolu_001",
        "name": "stock_on_hand",
        "args": {
            "item": "HORSE-FEED"
        }
    }

CALL:

    result = run_tool(
        call,
        allowed,
        ctx
    )

EXPECTED PROCESSING:

    1. Resolve stock_on_hand from allowed.

    2. Inspect its Python parameters.

    3. Validate the argument names.

    4. Invoke stock_on_hand(ctx, item=...).

    5. Retrieve and filter INVENTORY records.

    6. Calculate the returned row count.

    7. Shape the result for Claude.

    8. Prepare the stored representation.

    9. Return ToolOutcome.

POSSIBLE RESULT ATTRIBUTES:

    result.status

        "OK"

    result.name

        "stock_on_hand"

    result.module

        "INVENTORY"

    result.rows

        Number of matching stock records.

    result.model_text

        Serialized response text.


31. EXAMPLE FUNCTION CALL - DENIED
-----------------------------------------------------------------------------
INPUT:

    call = {
        "id": "toolu_002",
        "name": "delete_supplier",
        "args": {
            "supplier_id": 101
        }
    }

Assume delete_supplier is not in allowed.

CALL:

    result = run_tool(
        call,
        allowed,
        ctx
    )

RESULT:

    result.status

        "DENIED"

    result.error

        "not a tool of this employee"

    result.module

        "UNKNOWN"

BUSINESS SIGNIFICANCE:

    The executor refuses to invoke a tool
    that is not registered for the employee.


32. EXAMPLE FUNCTION CALL - INVALID ARGUMENT
-----------------------------------------------------------------------------
INPUT:

    call = {
        "id": "toolu_003",
        "name": "item_details",
        "args": {
            "unknown_id": 101
        }
    }

Assume item_details is registered with:

    item_details(ctx, item_id)

The submitted argument unknown_id is not
part of the function signature.

RESULT:

    status:
        ERROR

    error:
        "unknown arguments ['unknown_id']"

The tool function is not invoked.


33. EXAMPLE FUNCTION CALL - LARGE ERP RESULT
-----------------------------------------------------------------------------
Assume Claude requests:

    list_suppliers

The registered tool retrieves a large
supplier dataset.

The executor:

    1. Receives the full Python result.

    2. Applies the configured row limit.

    3. Reduces the row cap if needed.

    4. Applies final character cutting
       if the result remains too large.

    5. Returns the shaped response to Claude.

    6. Prepares an independently limited
       stored representation.

The model can then continue reasoning
using the returned subset.

IMPORTANT:

    The executor does not automatically
    request additional ERP pages.

    A narrower follow-up lookup may be
    needed to retrieve relevant information.


34. STATUS CLASSIFICATION
-----------------------------------------------------------------------------
The executor returns three status values.

STATUS: OK

    Meaning:

        The registered tool executed successfully
        and its result was processed.

STATUS: DENIED

    Meaning:

        The requested tool was not present
        in the allowed registry.

STATUS: ERROR

    Meaning:

        The tool request or execution failed.

        Examples:

            Unknown argument.
            Invalid input.
            ERP ApiError.
            Python TypeError.
            Unexpected tool exception.

IMPORTANT:

    DENIED specifically represents an unknown
    or disallowed tool in the current code.

    An ERP authorization failure raised as
    ApiError is returned as ERROR, not DENIED.

    No automatic retry mechanism is implemented
    by run_tool().


35. SECURITY AND GOVERNANCE CONSIDERATIONS
-----------------------------------------------------------------------------
This module implements several important
execution controls.

A. TOOL ALLOWLIST

    Requested tools must exist in allowed.

B. PARAMETER NAME VALIDATION

    Unknown function argument names are rejected.

C. AUTHENTICATED EXECUTION CONTEXT

    Registered functions receive ToolContext.

D. ERP AUTHORIZATION BOUNDARY

    Actual ERP access depends on the
    authenticated Platform client and
    downstream resource-server checks.

E. STRUCTURED ERROR OUTCOMES

    Tool failures are returned in a
    standardized format when caught.

F. MODEL RESULT SIZE CONTROL

    Excessive ERP responses are shortened
    before being returned to Claude.

G. EXECUTION TIMING

    Tool-processing duration is recorded.

H. AUDIT-ORIENTED METADATA

    Tool identity, arguments, outcome, and
    result information are available to
    the surrounding Engine.

I. CENTRALIZED TOOL DISPATCH

    Employee-specific tools are executed
    through the same shared mechanism.

IMPORTANT SECURITY LIMITATIONS:

    - The executor does not independently
      validate all arguments against JSON Schema.

    - The executor does not implement a timeout
      around the registered function call.

    - The executor does not redact sensitive
      information from model_text or stored_json.

    - The executor does not independently
      authorize individual ERP records.

    - The executor does not prevent a permitted
      tool implementation from performing writes.

    - The executor does not implement rate
      limiting or retry policies.

    These concerns must be addressed by the
    Platform, Engine, tool implementations,
    and ERP services where applicable.


36. RELATIONSHIP TO REX'S tools.py
-----------------------------------------------------------------------------
Rex's tools.py defines:

    TOOLS = Toolbox("replenisher")

and registers business investigation functions.

Examples include:

    stock_on_hand
    item_details
    price_history
    list_suppliers
    open_requisitions
    upcoming_race_meetings
    upcoming_club_events

Each registered tool has a ToolSpec describing
its callable function and metadata.

The Workforce Engine supplies the permitted
tool specifications to run_tool().

ARCHITECTURAL RESPONSIBILITIES:

    replenisher/tools.py:

        Defines Rex's business-specific
        read operations.

    engine/executor.py:

        Validates and executes one
        registered tool request.

    platform/tools.py:

        Provides shared tool definitions,
        contexts, schemas, and utilities.

    platform/api.py:

        Provides the shared ERP API client
        and related error handling.

    replenisher/employee.py:

        Performs deterministic preparation,
        planning, and controlled execution.

    Workforce orchestration layer:

        Coordinates model interaction,
        tool execution, and workflow progression.

This separation allows different AI employees
to reuse the executor without duplicating
the tool execution framework.


37. FUNCTIONAL RESPONSIBILITY MATRIX
-----------------------------------------------------------------------------
Component             Responsibility
-----------------------------------------------------------------------------
ToolOutcome           Structured tool execution result.

_dumps()              Compact JSON serialization.

count_rows()          Estimate result record count.

_cut()                Recursively shorten lists.

shape_for_model()     Enforce model-oriented result
                      size controls.

run_tool()            Validate and execute one
                      registered tool request.

allowed               Registry of permitted ToolSpec
                      definitions.

ToolContext           Runtime context supplied to
                      registered tool functions.

ToolSpec              Registered tool metadata
                      and callable reference.

ToolInputError        Tool input validation failure.

ApiError              ERP API client failure.

logging               Record denied tool requests
                      and unexpected failures.

time.monotonic()      Measure elapsed processing time.


38. TECHNICAL LIMITATIONS AND DESIGN BOUNDARIES
-----------------------------------------------------------------------------
A. ONE TOOL CALL PER INVOCATION

    run_tool() processes one tool-use request.

    It does not execute an entire sequence
    of model tool calls by itself.

B. NO TOOL DISCOVERY

    The function uses the supplied allowed
    registry rather than discovering tools.

C. NO DIRECT OAUTH IMPLEMENTATION

    Token acquisition is delegated to
    shared Platform components.

D. NO DIRECT ERP ENDPOINT KNOWLEDGE

    Endpoint paths belong to registered tools.

E. NO FULL JSON SCHEMA VALIDATION

    Argument-name checks are implemented,
    but complete schema validation is not
    visible in this module.

F. NO EXECUTION TIMEOUT

    A slow tool invocation may remain blocked
    until its underlying operation returns
    or fails through another layer.

G. NO AUTOMATIC RETRIES

    Failed tool operations are not retried
    by this function.

H. NO RESULT PAGINATION

    Large results are shortened rather
    than automatically paginated.

I. MODEL OUTPUT MAY NOT BE VALID JSON

    Final character truncation may cut a
    serialized JSON document mid-structure.

J. ROW LIMIT IS PER LIST

    The total number of nested records
    may exceed max_rows.

K. CHARACTERS ARE NOT TOKENS

    max_chars does not provide an exact
    model token-budget guarantee.

L. STORED RESULT MAY BE TRUNCATED

    The audit-oriented representation is
    not guaranteed to preserve full data.

M. NO PERSISTENCE

    run_tool() returns ToolOutcome;
    it does not directly insert audit records.

N. NO INTERNAL DATA REDACTION

    Response fields are not filtered
    for confidential information here.

O. NO BUSINESS DECISION-MAKING

    The executor does not determine
    requisition quantities, prices,
    or approval dispositions.


39. END-TO-END BUSINESS EXAMPLE
-----------------------------------------------------------------------------
SCENARIO:

    Rex investigates whether the Turf Club
    should replenish horse feed inventory.

STEP 1 - CLAUDE REQUESTS A TOOL

    Tool:

        stock_on_hand

    Arguments:

        {"item": "HORSE-FEED"}

STEP 2 - WORKFORCE ENGINE DISPATCHES THE CALL

    The Engine invokes:

        run_tool(call, allowed, ctx)

STEP 3 - EXECUTOR VALIDATES THE TOOL

    Confirms stock_on_hand exists in
    Rex's allowed registry.

STEP 4 - EXECUTOR VALIDATES ARGUMENT NAMES

    Confirms item is a recognized
    function parameter.

STEP 5 - EXECUTOR INVOKES THE PYTHON TOOL

    spec.fn(ctx, item="HORSE-FEED")

STEP 6 - TOOL CALLS THE INVENTORY API

    ctx.get("INVENTORY", "/stock")

STEP 7 - ERP RETURNS STOCK RECORDS

    The registered tool filters matching
    stock records.

STEP 8 - EXECUTOR SHAPES THE RESULT

    Limits the data according to
    TOOL_RESULT_MAX_ROWS and
    TOOL_RESULT_MAX_CHARS.

STEP 9 - EXECUTOR BUILDS ToolOutcome

    Includes:

        status
        rows
        model_text
        stored_json
        duration_ms
        truncated

STEP 10 - ENGINE RETURNS THE RESULT TO CLAUDE

    Claude can use the information
    to continue its investigation.

STEP 11 - CLAUDE PRODUCES A PROPOSAL

    After its investigation, Claude may
    submit a structured replenishment proposal.

STEP 12 - DETERMINISTIC PLANNING

    Rex.plan() validates the proposal
    against ERP facts and business policies.

STEP 13 - CONTROLLED BUSINESS EXECUTION

    The shared Workforce Engine applies
    the relevant execution and approval rules.

    Rex.execute() subsequently performs
    the permitted Procurement API write.

BUSINESS OUTCOME:

    Claude can investigate ERP information
    through a constrained execution mechanism
    without receiving unrestricted direct
    access to enterprise applications.


40. FUNCTIONAL SUMMARY
-----------------------------------------------------------------------------
engine/executor.py is the shared tool execution
component of the Enterprise AI Workforce Engine.

Its responsibilities are:

    1. Receive a structured AI tool-use request.

    2. Resolve the requested tool against
       the employee's allowed registry.

    3. Reject unknown or disallowed tools.

    4. Validate submitted argument names.

    5. Invoke the registered Python function
       with the supplied ToolContext.

    6. Convert expected execution failures
       into structured error outcomes.

    7. Capture unexpected tool failures.

    8. Measure execution duration.

    9. Count returned business records.

   10. Truncate large model-visible responses.

   11. Prepare an audit-oriented result.

   12. Return a standardized ToolOutcome.

BUSINESS BENEFIT:

    Enables Enterprise AI employees to investigate
    business information using authorized tools
    while maintaining application-controlled
    execution boundaries.

TECHNICAL BENEFIT:

    Provides one reusable implementation for
    tool dispatch, validation, result shaping,
    error handling, and execution metadata.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    An LLM should request business capabilities,
    not directly control enterprise infrastructure.

    A governed execution layer must determine:

        - Which tools are available.
        - Which functions can be executed.
        - How tool inputs are handled.
        - How failures are reported.
        - How much information is returned.
        - What execution metadata is captured.

    The AI reasons.

    The registered tools retrieve business facts.

    The executor controls tool invocation.

    The ERP enforces API authorization.

    Deterministic business logic governs
    subsequent enterprise transactions.

=============================================================================
"""

@dataclass
class ToolOutcome:
    tool_use_id: str
    name: str
    module: str
    arguments: dict[str, Any]
    status: str                  # OK / DENIED / ERROR
    rows: int | None
    model_text: str              # what the model sees (truncated JSON or an error sentence)
    stored_json: str | None      # full result kept for the audit
    error: str | None
    duration_ms: int
    truncated: bool = False


def _dumps(value: Any) -> str:
    return json.dumps(value, ensure_ascii=False, default=str, separators=(",", ":"))


def count_rows(result: Any) -> int:
    if isinstance(result, list):
        return len(result)
    if isinstance(result, dict):
        lists = [len(v) for v in result.values() if isinstance(v, list) and v and isinstance(v[0], dict)]
        if lists:
            return max(lists)
        return 0 if result.get("found") is False else 1
    return 0 if result is None else 1


def _cut(value: Any, max_rows: int) -> tuple[Any, bool]:
    if isinstance(value, list):
        cut = len(value) > max_rows
        items = []
        for v in value[:max_rows]:
            nv, c = _cut(v, max_rows)
            items.append(nv)
            cut = cut or c
        return items, cut
    if isinstance(value, dict):
        out, cut = {}, False
        for k, v in value.items():
            out[k], c = _cut(v, max_rows)
            cut = cut or c
        return out, cut
    return value, False


def shape_for_model(result: Any, max_rows: int, max_chars: int) -> tuple[str, bool]:
    total = count_rows(result)
    rows = max_rows
    while True:
        shaped, cut = _cut(result, rows)
        if cut:
            shaped = {"truncated": True, "rowCount": total,
                      "note": f"Only the first {rows} rows of each list are included.", "data": shaped}
        text = _dumps(shaped)
        if len(text) <= max_chars or rows <= 5:
            break
        rows = max(rows // 2, 5)
    if len(text) > max_chars:
        return text[:max_chars] + " ...[cut: the result is too large; use a narrower lookup]", True
    return text, cut


def run_tool(call: dict[str, Any], allowed: dict[str, ToolSpec], ctx: ToolContext) -> ToolOutcome:
    name = call.get("name") or ""
    args = call.get("args") or {}
    tool_use_id = call.get("id") or ""
    spec = allowed.get(name)
    started = time.monotonic()

    def outcome(status, text, rows=None, stored=None, error=None, truncated=False):
        return ToolOutcome(tool_use_id, name, spec.module if spec else "UNKNOWN", args, status, rows, text, stored, error,
                           int((time.monotonic() - started) * 1000), truncated)

    if spec is None:
        log.warning("DENIED unknown tool %s for %s", name, ctx.employee_code)
        return outcome("DENIED", f"'{name}' is not one of your tools.", error="not a tool of this employee")
    params = inspect.signature(spec.fn).parameters
    unknown = [k for k in args if k not in params]
    if unknown:
        return outcome("ERROR", f"Unknown argument(s) {unknown} for {name}; allowed: {list(spec.properties)}.",
                       error=f"unknown arguments {unknown}")
    try:
        result = spec.fn(ctx, **args)
    except ToolInputError as e:
        return outcome("ERROR", f"Invalid input: {e}", error=str(e))
    except ApiError as e:
        return outcome("ERROR", f"The lookup failed: {e}", error=str(e))
    except TypeError as e:
        return outcome("ERROR", f"Invalid arguments for {name}: {e}", error=str(e))
    except Exception as e:  # noqa: BLE001 - a broken tool must not break the run
        log.exception("Tool %s failed", name)
        return outcome("ERROR", f"The lookup failed with an internal error ({e.__class__.__name__}).", error=repr(e)[:900])
    text, truncated = shape_for_model(result, ctx.cfg.TOOL_RESULT_MAX_ROWS, ctx.cfg.TOOL_RESULT_MAX_CHARS)
    stored = _dumps(result)
    if len(stored) > ctx.cfg.STORED_RESULT_MAX_CHARS:
        stored = _dumps({"truncated": True, "note": "result too large to keep", "preview": text})
    return outcome("OK", text, rows=count_rows(result), stored=stored, truncated=truncated)
