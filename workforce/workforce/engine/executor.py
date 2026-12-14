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


"""
=============================================================================
FUNCTIONAL DOCUMENTATION
Function: _cut(value, max_rows) -> tuple[Any, bool]
Purpose: Limit the Number of Records in Nested ERP Results
=============================================================================

1. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This function recursively processes lists and dictionaries,
retaining at most max_rows elements from each list.

It returns TWO values:

    First:
        The reduced data (same type as the input).

    Second:
        Boolean indicating whether any list was truncated.

2. EXAMPLE - INVENTORY API RESPONSE
-----------------------------------------------------------------------------
Assume Rex receives five inventory records.

Function call:

    reduced, truncated = _cut(
        inventory_records,
        max_rows=2
    )

Original records:
    Horse Feed, Straw, Oats, Water, Beer

Returned records:
    Horse Feed, Straw

Returned data type:
    list

truncated:
    True (Boolean)

Explanation:
    Only the first two records are retained.

3. NESTED DATA EXAMPLE
-----------------------------------------------------------------------------
Input:

    {
        "warehouse": "Main Store",
        "items": [10, 20, 30, 40]
    }

Function call:

    reduced, truncated = _cut(data, 2)

Returned value:

    {
        "warehouse": "Main Store",
        "items": [10, 20]
    }

truncated:
    True (Boolean)

Explanation:
    Dictionary fields remain intact, but nested lists
    are limited to two elements.

4. IMPORTANT BEHAVIOR
-----------------------------------------------------------------------------
- Processes lists and dictionaries recursively.
- Applies max_rows independently to every list.
- Preserves dictionary keys and their order.
- Leaves ordinary values such as strings and numbers unchanged.
- Returns False when no list elements are removed.
- Does not modify the original input lists or dictionaries.
- Does not serialize data into JSON.
- Does not apply character or token limits.

=============================================================================
"""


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


"""
=============================================================================
FUNCTIONAL DOCUMENTATION
Function: shape_for_model(result, max_rows, max_chars)
Purpose: Limit ERP Tool Results Before Returning Them to Claude
=============================================================================

1. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
This function prepares ERP tool results for Anthropic Claude while limiting
the amount of information returned to the AI model.

For example, Rex may request inventory information and receive 500 records
from the Spring Boot Inventory REST API.

Sending all 500 records to Claude could consume unnecessary tokens.

This function reduces the result size using two configurable limits:

    max_rows:
        Maximum number of records retained from each list initially.

    max_chars:
        Maximum number of characters in the serialized result.

The function returns TWO values:

    First value:
        A string containing the serialized result.

    Second value:
        A Boolean indicating whether the result was truncated.


2. EXAMPLE 1 - SMALL ERP RESPONSE
-----------------------------------------------------------------------------
Function call:

    text, truncated = shape_for_model(
        result,
        max_rows=20,
        max_chars=4000
    )

Assume the ERP returns three inventory items:

    Horse Feed
    Bottled Water
    Straw Bales

Result:

    text:
        JSON string containing all three inventory records.

    truncated:
        False (Boolean)

Explanation:

    The complete ERP response fits within both limits.
    No information needs to be removed.


3. EXAMPLE 2 - TOO MANY INVENTORY RECORDS
-----------------------------------------------------------------------------
Assume the Inventory API returns 100 inventory records.

Function call:

    text, truncated = shape_for_model(
        result,
        max_rows=20,
        max_chars=4000
    )

Processing:

    Original records:
        100

    Maximum initial records per list:
        20

    Records retained in the top-level list:
        20

The returned JSON text contains a structure similar to:

    {
        "truncated": true,
        "rowCount": 100,
        "note": "Only the first 20 rows of each list are included.",
        "data": [
            ... first 20 records ...
        ]
    }

Return values:

    text:
        JSON string containing the truncated response.

    truncated:
        True (Boolean)

Explanation:

    Claude receives a limited sample rather than
    the entire ERP response.

    The original row count is included for context.

    The example above is an illustration;
    the ellipsis is not literal valid JSON.


4. EXAMPLE 3 - RESULT STILL TOO LARGE
-----------------------------------------------------------------------------
Assume the first 20 inventory records produce
a JSON string longer than 4000 characters.

The function progressively reduces the row limit:

    First attempt:
        20 rows

    Second attempt:
        10 rows

    Third attempt:
        5 rows

After each attempt, the result is serialized again.

If the result fits within max_chars:

    The function returns the shortened JSON string.

If the result still exceeds max_chars:

    The function returns the first 4000 characters,
    followed by:

        ...[cut: the result is too large; use a narrower lookup]

    truncated:
        True (Boolean)

IMPORTANT:

    This final character-level truncation can produce
    incomplete JSON.

    The returned text is intended for Claude to read,
    not necessarily for another application to parse.


5. IMPORTANT IMPLEMENTATION DETAILS
-----------------------------------------------------------------------------
- count_rows(result) determines the original row count.

- _cut(result, rows) reduces list contents according
  to the current row limit.

- _dumps(shaped) converts the result into a JSON string.

- The initial row limit is max_rows.

- If the serialized result is too large, the row limit
  is repeatedly reduced by approximately half.

- The reduction stops when the text fits max_chars
  or the row limit reaches 5 or fewer.

- The function does not modify the original ERP response
  directly in the shown implementation.

- A truncated response includes the original row count
  when _cut() reports that rows were removed.

- A response may be truncated because of the row limit,
  the character limit, or both.

- If a result is already shorter than max_chars,
  the function returns it without further reduction.

- The function does not calculate monetary costs or tokens.
  It controls result size in characters and list rows.


6. REAL-WORLD BUSINESS BENEFIT
-----------------------------------------------------------------------------
Consider Rex investigating inventory across 50 Turf Club locations.

The Inventory API might return thousands of stock records.

Instead of passing every record to Claude, shape_for_model()
returns a smaller representation.

This helps:

    - Reduce unnecessary model input.
    - Control LLM token consumption.
    - Avoid oversized investigation responses.
    - Encourage narrower ERP lookups when necessary.

IMPORTANT:

    Reducing characters does not guarantee a particular
    token count or model processing cost.

    The exact effect depends on the model tokenizer.

=============================================================================
"""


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


"""
=============================================================================
FUNCTIONAL AND TECHNICAL DOCUMENTATION
Function: run_tool(call, allowed, ctx) -> ToolOutcome
Module: workforce/engine/executor.py
Purpose: Safely Dispatch an AI Employee's Tool Request and Return the Result
=============================================================================

1. FUNCTIONAL PURPOSE
-----------------------------------------------------------------------------
The run_tool() function executes a tool requested by an AI employee
during its LangGraph investigation.

For example, Rex - AI Stores Replenisher - may need to investigate:

    - Upcoming race meetings.
    - Inventory quantities at different stock locations.
    - Historical purchasing prices.
    - Outstanding purchase requisitions.
    - Supplier information.

Claude identifies which investigation tool to use and provides
the required arguments.

However, Claude does not directly execute the ERP REST API calls.

Instead, the Workforce Engine receives Claude's tool request
and passes it to run_tool().

The function:

    1. Identifies the requested tool.

    2. Checks whether that tool is registered for the employee.

    3. Checks whether the supplied argument names are recognized.

    4. Executes the registered Python tool function.

    5. Handles input, API, and execution errors.

    6. Converts successful results into model-readable text.

    7. Applies configured result-size limits.

    8. Prepares a stored representation for auditing.

    9. Measures execution duration.

   10. Returns a structured ToolOutcome object.

IMPORTANT:

    run_tool() executes only registered tools present
    in the supplied allowed dictionary.

    It does not allow Claude to execute arbitrary Python
    functions simply by supplying a function name.

    It also does not independently authorize ERP requests.

    ERP authentication and authorization are handled
    by the ToolContext, registered tool implementation,
    and downstream ERP security mechanisms.


=============================================================================
2. REAL-LIFE ANALOGY - AN EMPLOYEE REQUESTING INFORMATION
=============================================================================

Imagine Rex is a human Stores Replenisher.

Rex needs to know whether an upcoming race meeting
might increase demand for horse feed and stable supplies.

Rex asks:

    "Please check race meetings scheduled during
     the next 14 days."

A human supervisor would verify:

    - Is this an approved information request?

    - Is the employee allowed to use this information source?

    - What parameters are required?

    - Which system must be consulted?

The supervisor then retrieves the information and
returns the results.

run_tool() performs a similar technical responsibility.

    Claude:
        Requests the investigation.

    run_tool():
        Validates and dispatches the request.

    Registered Tool:
        Performs the business-specific lookup.

    ToolContext:
        Provides the execution environment,
        including access to configured ERP services.

    ERP:
        Returns the requested business information.

    ToolOutcome:
        Carries the result or error back
        to the LangGraph workflow.


=============================================================================
3. FUNCTION SIGNATURE
=============================================================================

    def run_tool(
        call: dict[str, Any],
        allowed: dict[str, ToolSpec],
        ctx: ToolContext
    ) -> ToolOutcome:

The function receives three arguments.

ARGUMENT 1 - call

    Data type:
        dict[str, Any]

    Description:
        A dictionary representing one tool request.

    Expected fields:

        name:
            Registered tool name.

        args:
            Dictionary of tool arguments.

        id:
            Tool-call identifier.


ARGUMENT 2 - allowed

    Data type:
        dict[str, ToolSpec]

    Description:
        Dictionary mapping permitted tool names
        to their registered ToolSpec objects.

    Example keys:

        upcoming_race_meetings
        stock_on_hand
        price_history


ARGUMENT 3 - ctx

    Data type:
        ToolContext

    Description:
        Execution context supplied by the Workforce Engine.

    The supplied code accesses:

        ctx.employee_code

        ctx.cfg.TOOL_RESULT_MAX_ROWS

        ctx.cfg.TOOL_RESULT_MAX_CHARS

        ctx.cfg.STORED_RESULT_MAX_CHARS

    Registered tools receive this context
    when they are executed.


RETURN VALUE

    Data type:
        ToolOutcome

    Description:
        Structured information describing
        one tool execution result.

    It contains the tool identity,
    arguments, execution status,
    model-readable response, stored result,
    error information, execution duration,
    and truncation indicator.


=============================================================================
4. EXAMPLE 1 - CLAUDE REQUESTS UPCOMING RACE MEETINGS
=============================================================================

BUSINESS SCENARIO:

    Rex is investigating low inventory quantities.

    The Turf Club has a race meeting approaching.

    Rex wants to identify scheduled meetings
    over the next 14 days.

STEP 1 - CLAUDE RETURNS A TOOL REQUEST

The model produces a tool-call structure
containing the tool name and its arguments.

Example Claude tool-use content:

    {
        "type": "tool_use",
        "id": "toolu_01R",
        "name": "upcoming_race_meetings",
        "input": {
            "days": 14
        }
    }

IMPORTANT:

    This is the Anthropic tool-use representation.

    LangChain normalizes the arguments into
    a dictionary containing the "args" field.

STEP 2 - LANGGRAPH RECEIVES THE NORMALIZED TOOL CALL

The call passed to run_tool() is:

    {
        "id": "toolu_01R",
        "name": "upcoming_race_meetings",
        "args": {
            "days": 14
        }
    }

STEP 3 - LANGGRAPH INVOKES run_tool()

    result = run_tool(
        call,
        allowed,
        ctx
    )

STEP 4 - run_tool() EXTRACTS THE NAME

    name = call.get("name") or ""

Result:

    name = "upcoming_race_meetings"

Data type:

    str

STEP 5 - run_tool() EXTRACTS THE ARGUMENTS

    args = call.get("args") or {}

Result:

    {
        "days": 14
    }

Data type:

    dict

STEP 6 - run_tool() EXTRACTS THE TOOL IDENTIFIER

    tool_use_id = call.get("id") or ""

Result:

    tool_use_id = "toolu_01R"

STEP 7 - FIND THE REGISTERED TOOL

    spec = allowed.get(name)

The allowed dictionary contains a ToolSpec
registered under:

    upcoming_race_meetings

The returned ToolSpec provides:

    spec.fn:
        The registered Python callable.

    spec.module:
        The ERP module associated with the tool.

    spec.properties:
        The tool's declared input properties.

STEP 8 - EXECUTE THE REGISTERED FUNCTION

    result = spec.fn(ctx, **args)

Python expands the argument dictionary.

This is equivalent to:

    result = spec.fn(ctx, days=14)

For Rex's race meeting tool, this eventually
executes its business-specific ERP lookup.

The call is associated with the RACING module.

An illustrative REST request is:

    GET /api/v1/race-meetings

The exact HTTP endpoint and query parameters
are determined by the registered tool function.

STEP 9 - ERP RETURNS BUSINESS INFORMATION

Illustrative result:

    [
        {
            "id": 41,
            "meetingCode": "RSTC-2026-12-07",
            "meetingDate": "2026-12-07",
            "venueCode": "RSTC",
            "venue": "Rollingstone Park",
            "status": "OPEN"
        }
    ]

Result data type:

    list containing a dictionary

STEP 10 - SHAPE THE RESULT FOR CLAUDE

    text, truncated = shape_for_model(
        result,
        ctx.cfg.TOOL_RESULT_MAX_ROWS,
        ctx.cfg.TOOL_RESULT_MAX_CHARS
    )

Assuming the result fits within configured limits:

    truncated = False

The model-readable text contains a JSON
representation of the ERP result.

STEP 11 - PREPARE THE STORED RESULT

    stored = _dumps(result)

The result is serialized for operational storage.

STEP 12 - RETURN ToolOutcome

Illustrative outcome fields:

    tool_use_id:
        toolu_01R

    name:
        upcoming_race_meetings

    module:
        RACING

    arguments:
        {"days": 14}

    status:
        OK

    rows:
        1

    model_text:
        JSON text containing the meeting information.

    stored_json:
        Serialized ERP response.

    error:
        None

    duration_ms:
        Measured execution duration.

    truncated:
        False

BUSINESS RESULT:

    Rex receives information about upcoming race meetings.

    Claude can use the information to evaluate whether
    the replenishment proposal should account for
    an upcoming race day.

    run_tool() itself does not decide
    how much inventory to requisition.


=============================================================================
5. EXAMPLE 2 - CLAUDE REQUESTS INVENTORY STOCK INFORMATION
=============================================================================

BUSINESS SCENARIO:

    Rex wants to investigate where horse feed
    is physically stored across the Turf Club.

STEP 1 - CLAUDE TOOL REQUEST

    {
        "id": "toolu_02R",
        "name": "stock_on_hand",
        "args": {
            "item": "FEED-OATS-25"
        }
    }

STEP 2 - LANGGRAPH CALLS THE EXECUTOR

    result = run_tool(
        call,
        allowed,
        ctx
    )

STEP 3 - REGISTERED FUNCTION IS IDENTIFIED

    name = "stock_on_hand"

The allowed dictionary resolves:

    allowed["stock_on_hand"]

The tool belongs to the INVENTORY ERP module.

STEP 4 - ARGUMENT VALIDATION

The registered Python function accepts
an argument named:

    item

The supplied argument dictionary contains:

    {
        "item": "FEED-OATS-25"
    }

The argument name is recognized.

STEP 5 - FUNCTION EXECUTION

    result = spec.fn(
        ctx,
        item="FEED-OATS-25"
    )

STEP 6 - EXAMPLE ERP RESPONSE

    [
        {
            "itemId": 3,
            "sku": "FEED-OATS-25",
            "location": "MAIN_STORE",
            "quantity": 3.0
        },
        {
            "itemId": 3,
            "sku": "FEED-OATS-25",
            "location": "STABLE_STORE",
            "quantity": 1.0
        }
    ]

This is illustrative ERP data.

The actual structure depends on
the registered inventory tool and ERP API.

STEP 7 - RESULT ACCOUNTING

Assuming count_rows() recognizes this list:

    rows = 2

The returned ToolOutcome contains:

    status:
        OK

    module:
        INVENTORY

    rows:
        2

    truncated:
        False

    error:
        None

BUSINESS INTERPRETATION:

    Rex learns that the item is distributed
    across two stock locations.

    Total physical quantity in this example:

        3 + 1 = 4 bags.

IMPORTANT:

    run_tool() does not calculate
    the total of 4 bags.

    It returns the underlying tool result.

    Any subsequent interpretation belongs
    to Claude or deterministic business code.


=============================================================================
6. EXAMPLE 3 - CLAUDE REQUESTS PRICE HISTORY
=============================================================================

BUSINESS SCENARIO:

    Rex wants to understand the club's
    historical purchase price for horse feed.

STEP 1 - CLAUDE TOOL CALL

    {
        "id": "toolu_03R",
        "name": "price_history",
        "args": {
            "sku": "FEED-OATS-25",
            "orders_to_scan": 25
        }
    }

STEP 2 - REGISTERED TOOL LOOKUP

    spec = allowed.get("price_history")

STEP 3 - ARGUMENT VALIDATION

The Python function is expected to accept:

    sku

    orders_to_scan

Both argument names are recognized.

STEP 4 - FUNCTION EXECUTION

    result = spec.fn(
        ctx,
        sku="FEED-OATS-25",
        orders_to_scan=25
    )

STEP 5 - ILLUSTRATIVE ERP RESULT

    [
        {
            "purchaseOrder": "PO-2026-0091",
            "sku": "FEED-OATS-25",
            "unitPrice": 21.50,
            "supplier": "Regional Feed Supplier",
            "orderDate": "2026-11-20"
        },
        {
            "purchaseOrder": "PO-2026-0068",
            "sku": "FEED-OATS-25",
            "unitPrice": 21.00,
            "supplier": "Regional Feed Supplier",
            "orderDate": "2026-10-15"
        }
    ]

STEP 6 - SUCCESSFUL ToolOutcome

    status:
        OK

    rows:
        2

    module:
        PROCUREMENT

    error:
        None

STEP 7 - BUSINESS INTERPRETATION

Claude may compare:

    ERP standard cost:
        $21.50 per bag.

    Recent purchasing price:
        $21.50 per bag.

The AI can then propose an estimated unit cost.

IMPORTANT:

    run_tool() performs no price comparison.

    It only dispatches the request
    and prepares the response.


=============================================================================
7. EXAMPLE 4 - UNKNOWN TOOL REQUEST IS DENIED
=============================================================================

BUSINESS SCENARIO:

    Suppose a model produces a request
    for an unregistered tool.

EXAMPLE INPUT:

    {
        "id": "toolu_04R",
        "name": "delete_inventory",
        "args": {
            "item_id": 3
        }
    }

The employee's allowed dictionary
does not contain:

    delete_inventory

PROCESSING:

    spec = allowed.get(name)

Result:

    spec = None

The function executes:

    if spec is None:

        log.warning(...)

        return outcome(
            "DENIED",
            "'delete_inventory' is not one of your tools.",
            error="not a tool of this employee"
        )

RETURNED OUTCOME:

    status:
        DENIED

    module:
        UNKNOWN

    error:
        not a tool of this employee

    model_text:
        'delete_inventory' is not one of your tools.

BUSINESS RESULT:

    The requested function is not executed.

    The model receives information that
    the tool is unavailable.

SECURITY SIGNIFICANCE:

    Claude cannot make an arbitrary
    Python function executable simply
    by naming it in a tool request.

IMPORTANT:

    This is tool dispatch allowlisting.

    It is not a replacement for
    Keycloak or ERP authorization.


=============================================================================
8. EXAMPLE 5 - UNKNOWN ARGUMENT IS REJECTED
=============================================================================

BUSINESS SCENARIO:

    Claude requests a valid tool
    but supplies an unsupported argument.

EXAMPLE INPUT:

    {
        "id": "toolu_05R",
        "name": "upcoming_race_meetings",
        "args": {
            "days": 14,
            "include_financials": true
        }
    }

IMPORTANT:

    The input above is JSON.

    The value true is a JSON Boolean.

    When decoded into Python,
    it becomes the Boolean True.

PROCESSING:

    params = inspect.signature(
        spec.fn
    ).parameters

The registered function is expected
to have parameters such as:

    ctx
    days

The argument name:

    include_financials

is not present in the function signature.

Therefore:

    unknown = ["include_financials"]

The function returns:

    status:
        ERROR

    error:
        unknown arguments ['include_financials']

    model_text:
        Unknown argument(s) ['include_financials']
        for upcoming_race_meetings;
        allowed: ['days'].

BUSINESS RESULT:

    The registered tool function
    is not executed.

IMPORTANT:

    The check validates argument names
    against the Python function signature.

    It does not independently validate
    every argument's value or JSON type.


=============================================================================
9. EXAMPLE 6 - MISSING REQUIRED ARGUMENT
=============================================================================

BUSINESS SCENARIO:

    Claude requests stock information
    without identifying the stock item.

EXAMPLE INPUT:

    {
        "id": "toolu_06R",
        "name": "stock_on_hand",
        "args": {}
    }

PROCESSING:

    name = "stock_on_hand"

    args = {}

The argument-name check finds
no unknown arguments.

The function then calls:

    spec.fn(ctx, **args)

Equivalent to:

    spec.fn(ctx)

If the registered stock_on_hand function
requires the item argument, Python raises:

    TypeError

The exception handler returns:

    status:
        ERROR

    model_text:
        Invalid arguments for stock_on_hand:
        <Python TypeError message>

    error:
        <Python TypeError message>

BUSINESS RESULT:

    The model is informed that
    required input information is missing.

IMPORTANT:

    Missing required arguments are not
    explicitly checked in the initial
    unknown-argument validation.

    They are handled through the
    later TypeError exception path.


=============================================================================
10. EXAMPLE 7 - BUSINESS INPUT VALIDATION ERROR
=============================================================================

BUSINESS SCENARIO:

    Claude supplies a parameter value
    rejected by a registered tool.

EXAMPLE INPUT:

    {
        "id": "toolu_07R",
        "name": "upcoming_race_meetings",
        "args": {
            "days": -5
        }
    }

Suppose the registered tool validates:

    1 <= days <= 60

and raises:

    ToolInputError

The executor catches the exception.

RETURNED OUTCOME:

    status:
        ERROR

    model_text:
        Invalid input: <validation message>

    error:
        <validation message>

BUSINESS RESULT:

    The invalid request does not produce
    a successful ERP lookup.

IMPORTANT:

    The validation rule belongs to
    the registered tool implementation.

    run_tool() does not itself enforce
    a minimum or maximum day count.


=============================================================================
11. EXAMPLE 8 - ERP REST API FAILURE
=============================================================================

BUSINESS SCENARIO:

    Rex requests inventory information.

    The Inventory microservice is unavailable.

EXAMPLE TOOL CALL:

    {
        "id": "toolu_08R",
        "name": "stock_on_hand",
        "args": {
            "item": "FEED-OATS-25"
        }
    }

The registered tool attempts
an authenticated ERP request.

Suppose the API client raises:

    ApiError

The executor catches the exception.

RETURNED OUTCOME:

    status:
        ERROR

    model_text:
        The lookup failed: <API error message>

    error:
        <API error message>

BUSINESS RESULT:

    The tool failure is converted
    into a structured ToolOutcome.

    The LangGraph workflow can continue
    according to its existing routing
    and model-tool interaction rules.

IMPORTANT:

    An API failure is not treated
    as a successful empty ERP response.


=============================================================================
12. EXAMPLE 9 - UNEXPECTED PYTHON EXCEPTION
=============================================================================

BUSINESS SCENARIO:

    A registered tool contains a programming defect.

For example, it raises:

    KeyError

The executor catches the exception using:

    except Exception as e:

It records the exception in the
application log.

The returned outcome contains:

    status:
        ERROR

    model_text:
        The lookup failed with an
        internal error (KeyError).

    error:
        A truncated Python representation
        of the original exception.

IMPORTANT:

    The model-visible response does not
    include the complete exception traceback.

    The application log receives
    the exception information.

    This handler catches ordinary
    Exception subclasses.

    It does not catch every BaseException
    subclass, such as KeyboardInterrupt.


=============================================================================
13. EXAMPLE 10 - LARGE ERP RESULT IS TRUNCATED FOR CLAUDE
=============================================================================

BUSINESS SCENARIO:

    A registered ERP tool returns
    hundreds of inventory records.

Passing every record to Claude
may increase token consumption.

The executor calls:

    shape_for_model(
        result,
        ctx.cfg.TOOL_RESULT_MAX_ROWS,
        ctx.cfg.TOOL_RESULT_MAX_CHARS
    )

ILLUSTRATIVE CONFIGURATION:

    TOOL_RESULT_MAX_ROWS:
        20

    TOOL_RESULT_MAX_CHARS:
        4000

Suppose the result contains:

    250 inventory rows.

The shaping function prepares
a shorter model-readable representation.

The returned values are:

    text:
        Shaped result text.

    truncated:
        Boolean indicating whether
        shaping truncated the result.

Assuming truncation occurred:

    truncated = True

BUSINESS BENEFIT:

    Limit the volume of ERP information
    sent back into the model's context.

IMPORTANT:

    Exact truncation behavior depends
    on the implementation of shape_for_model().

    The values above are illustrative,
    not claimed defaults.


=============================================================================
14. EXAMPLE 11 - STORED RESULT IS TOO LARGE
=============================================================================

The executor prepares a serialized
representation of the ERP result:

    stored = _dumps(result)

It then checks:

    if len(stored) > ctx.cfg.STORED_RESULT_MAX_CHARS:

If the serialized data exceeds
the configured limit, the code replaces
the stored representation with:

    {
        "truncated": true,
        "note": "result too large to keep",
        "preview": "<model-readable preview>"
    }

IMPORTANT:

    The JSON above illustrates the
    data structure.

    The preview is actually populated
    with the value of text.

BUSINESS PURPOSE:

    Avoid storing an excessively large
    tool result in the operational database.

    Retain a preview when possible.

IMPORTANT DISTINCTION:

    TOOL_RESULT_MAX_CHARS:

        Controls model-readable output.

    STORED_RESULT_MAX_CHARS:

        Controls the size of the
        serialized result retained
        for operational storage.

These are separate limits.

The stored representation may therefore
differ from the result seen by Claude.


=============================================================================
15. EXAMPLE 12 - HOW TOOL RESULTS RETURN TO CLAUDE
=============================================================================

The executor returns ToolOutcome
to the LangGraph tools node.

In graph.py, the tools node creates
a LangChain ToolMessage.

Illustrative flow:

    Claude tool call:

        upcoming_race_meetings(days=14)

                  |
                  v

    run_tool()

                  |
                  v

    Registered Python tool

                  |
                  v

    RACING ERP REST API

                  |
                  v

    ToolOutcome

                  |
                  v

    LangGraph ToolMessage

                  |
                  v

    Next Claude Messages API request

The ToolMessage uses:

    outcome.model_text

as the content returned to the model.

An illustrative Anthropic tool-result block is:

    {
        "type": "tool_result",
        "tool_use_id": "toolu_01R",
        "content": [
            {
                "id": 41,
                "meetingCode": "RSTC-2026-12-07",
                "meetingDate": "2026-12-07"
            }
        ]
    }

IMPORTANT:

    In the actual Anthropic request,
    tool_result.content may be serialized
    as a JSON string rather than the
    illustrative JSON array shown above.

    run_tool() does not directly construct
    the Anthropic tool_result envelope.

    LangGraph and LangChain handle
    the message conversion.


=============================================================================
16. EXAMPLE 13 - AUDITING A TOOL EXECUTION
=============================================================================

After run_tool() returns, graph.py
records the ToolOutcome using Store.

Conceptual call:

    store.tool_call(
        run_id,
        round_no,
        outcome
    )

ILLUSTRATIVE DATABASE RECORD:

    run_id:
        125

    round_no:
        2

    tool_use_id:
        toolu_01R

    tool_name:
        upcoming_race_meetings

    module_code:
        RACING

    arguments:
        {"days": 14}

    status:
        OK

    result_rows:
        1

    duration_ms:
        125

    error:
        None

BUSINESS PURPOSE:

    Allow operations and audit reviewers
    to identify:

        Which employee requested information.

        Which registered tool was invoked.

        What arguments were supplied.

        Which ERP module was involved.

        Whether the lookup succeeded.

        How long the lookup took.

IMPORTANT:

    The audit insert is performed
    by the graph's tools node through Store.

    run_tool() itself does not persist
    the ToolOutcome to MySQL.


=============================================================================
17. DETAILED EXPLANATION OF THE IMPLEMENTATION
=============================================================================

STEP A - EXTRACT REQUEST INFORMATION

    name = call.get("name") or ""

    args = call.get("args") or {}

    tool_use_id = call.get("id") or ""

Missing or falsey values are replaced
with empty strings or an empty dictionary.


STEP B - FIND THE REGISTERED ToolSpec

    spec = allowed.get(name)

If the name is missing from allowed:

    spec = None


STEP C - START EXECUTION TIMING

    started = time.monotonic()

This provides a monotonic clock value
for measuring elapsed execution time.

Unlike wall-clock time, a monotonic clock
is designed for measuring durations.


STEP D - DEFINE THE LOCAL OUTCOME FACTORY

    def outcome(...):

This nested helper constructs ToolOutcome
objects using common request information.

It calculates elapsed time in milliseconds:

    int(
        (time.monotonic() - started) * 1000
    )

Because the calculation uses int(),
fractional milliseconds are discarded.


STEP E - DENY UNREGISTERED TOOLS

    if spec is None:

Return a DENIED outcome.

The registered Python function
is not invoked.


STEP F - INSPECT PYTHON FUNCTION PARAMETERS

    params = inspect.signature(
        spec.fn
    ).parameters

The function checks whether each supplied
argument name exists in the signature.


STEP G - REJECT UNKNOWN ARGUMENT NAMES

    unknown = [
        k for k in args
        if k not in params
    ]

If unknown names exist:

    Return ERROR.


STEP H - EXECUTE THE REGISTERED TOOL

    result = spec.fn(
        ctx,
        **args
    )

The ** operator expands dictionary
entries into named Python arguments.


STEP I - HANDLE ERRORS

The executor distinguishes:

    ToolInputError:
        Business/tool input validation error.

    ApiError:
        ERP API access or execution failure.

    TypeError:
        Invalid Python function arguments.

    Exception:
        Unexpected tool execution failure.


STEP J - PREPARE MODEL-READABLE RESULTS

    text, truncated = shape_for_model(...)

This controls the result representation
returned to Claude.


STEP K - PREPARE STORED RESULTS

    stored = _dumps(result)

This serializes the result for storage.

If too large, the stored representation
is replaced with a truncated preview.


STEP L - COUNT RESULT ROWS

    rows = count_rows(result)

The exact count depends on
the count_rows() implementation.


STEP M - RETURN SUCCESS

    return outcome(
        "OK",
        text,
        rows=count_rows(result),
        stored=stored,
        truncated=truncated
    )


=============================================================================
18. WHAT run_tool() DOES NOT DO
=============================================================================

The function does not:

    - Decide which business investigation
      Claude should perform.

    - Construct tool schemas for Anthropic.

    - Call Claude.

    - Define the LangGraph graph.

    - Determine purchasing quantities.

    - Apply requisition approval thresholds.

    - Approve business transactions.

    - Create purchase requisitions itself.

    - Verify human approval roles.

    - Insert tool audit records directly.

    - Guarantee that every tool result
      contains accurate ERP information.

It is a generic tool dispatcher.

Business-specific capabilities belong
to the registered ToolSpec functions.


=============================================================================
19. SECURITY DESIGN PRINCIPLES
=============================================================================

The implementation applies several
important controls.

A. TOOL ALLOWLIST

    Only tools present in allowed
    can be executed.

B. ARGUMENT-NAME VALIDATION

    Unknown keyword names are rejected.

C. STRUCTURED ERROR HANDLING

    Expected and unexpected failures
    produce ToolOutcome records.

D. MODEL RESULT LIMITING

    Tool output can be shaped to reduce
    the information returned to Claude.

E. STORED RESULT LIMITING

    Large results may be reduced
    before operational persistence.

F. EXECUTION DURATION TRACKING

    Every returned ToolOutcome includes
    measured execution duration.

G. AUDIT INTEGRATION

    The graph can persist each ToolOutcome.

IMPORTANT LIMITATIONS:

    Argument validation is not equivalent
    to complete JSON Schema validation.

    The dispatcher does not independently
    enforce ERP resource-level permissions.

    The dispatcher does not provide
    network isolation or data redaction.

    Those controls must be provided
    by the surrounding architecture.


=============================================================================
20. FINAL FUNCTIONAL AND ARCHITECTURAL SUMMARY
=============================================================================

run_tool() is the controlled execution
interface between Claude's requested tools
and the Enterprise AI Workforce's
registered Python capabilities.

COMPLETE EXECUTION FLOW:

    Claude requests a tool.
            |
            v
    LangGraph receives the tool call.
            |
            v
    run_tool() checks the allowlist.
            |
            v
    run_tool() validates argument names.
            |
            v
    Registered Python function executes.
            |
            v
    ERP REST API returns business data.
            |
            v
    run_tool() shapes the result.
            |
            v
    ToolOutcome is returned.
            |
            v
    LangGraph records the tool activity.
            |
            v
    LangGraph returns the tool result to Claude.
            |
            v
    Claude continues its investigation.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    LLMs should not possess unrestricted
    execution privileges over enterprise systems.

    Instead, the application should expose
    explicitly registered capabilities
    through controlled execution interfaces.

    Claude chooses which registered tool
    to request.

    run_tool() checks and dispatches
    the request.

    Registered Python code performs
    the actual operation.

    Keycloak and the ERP enforce
    downstream security permissions.

    LangGraph coordinates the workflow.

    Store persists the resulting activity.

=============================================================================
"""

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
