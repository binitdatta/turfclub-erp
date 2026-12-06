"""Token usage and cost of one Messages API call, from LangChain's usage_metadata."""
from __future__ import annotations

from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal
from typing import Any

MTOK = Decimal(1_000_000)


"""
=============================================================================
FUNCTIONAL AND TECHNICAL DOCUMENTATION
Module: workforce/engine/usage.py
Component: Enterprise AI Workforce - LLM Usage and Cost Accounting
Purpose: Track Anthropic Claude Token Consumption, Prompt Cache Usage,
         and Estimated Model Processing Costs
=============================================================================

1. THE BIG PICTURE - WHY DOES AN AI WORKFORCE TRACK TOKENS?
-----------------------------------------------------------------------------
Imagine an organization employing hundreds of digital AI employees.

Some employees investigate inventory shortages.

Others analyze overdue receivables, prepare documents,
investigate supplier performance, or support business operations.

Each employee may invoke Anthropic Claude multiple times
during a single business assignment.

Unlike traditional software, where execution costs are often
dominated by fixed infrastructure expenses, hosted LLM services
also incur variable usage charges.

These charges are commonly based on the number and category
of tokens processed by the model.

The organization needs to answer questions such as:

    - How many tokens did Rex consume during an investigation?

    - How much did one replenishment workflow cost?

    - Which AI employee consumes the most model capacity?

    - How much of the model input was served from cache?

    - Is prompt caching reducing model processing costs?

    - What is the estimated monthly cost of the AI Workforce?

    - How does the AI operating cost compare with
      the business value generated?

usage.py provides the token accounting and cost calculation
capabilities required to support these questions.

IMPORTANT:

    This module does not invoke Anthropic Claude.

    It does not generate AI responses.

    It does not retrieve invoices from Anthropic.

    It interprets usage metadata already returned
    by a model interaction and calculates estimated costs
    using prices supplied by the application's configuration.


=============================================================================
2. REAL-LIFE ANALOGY - THE ELECTRICITY METER
=============================================================================

Consider a business that operates machinery.

The business needs to know:

    - How much electricity each machine consumes.

    - How much each unit of electricity costs.

    - How much the machine costs to operate.

An electricity meter measures consumption.

A billing calculation multiplies consumption
by the applicable unit price.

LLM token accounting follows a similar principle.

    Token usage:
        Quantity consumed.

    Price per million tokens:
        Unit price.

    Calculated cost:
        Estimated charge for consumption.

However, LLM services may have multiple pricing categories.

For example:

    Uncached input tokens.

    Output tokens.

    Cache creation tokens.

    Cache read tokens.

Each category can have a different configured price.

The Usage class tracks these categories separately.


=============================================================================
3. WHAT IS A TOKEN?
=============================================================================

A token is a unit of text processing used
by a language model.

A token is not necessarily one word.

Depending on the tokenizer and text:

    A word may correspond to one token.

    A longer word may require multiple tokens.

    Numbers, punctuation, and other text
    can also contribute tokens.

For an enterprise AI employee, model input can include:

    - System instructions.
    - Employee-specific business instructions.
    - ERP worklist information.
    - Conversation history.
    - Tool definitions.
    - Previous tool responses.

Model output may include:

    - Investigation tool requests.
    - Reasoning-related response content.
    - Structured proposal data.
    - Business explanations.

The usage metadata reports token counts
associated with the model interaction.

IMPORTANT:

    The Usage class does not tokenize text itself.

    It relies on metadata provided by LangChain.


=============================================================================
4. THE FOUR TOKEN CATEGORIES
=============================================================================

The Usage dataclass tracks four categories.

CATEGORY ONE - UNCACHED INPUT TOKENS

    input_tokens

    Represents the portion of input tokens
    not accounted for by cache reads or writes
    after normalization by from_message().

CATEGORY TWO - OUTPUT TOKENS

    output_tokens

    Represents tokens reported as output
    by the model interaction.

CATEGORY THREE - CACHE CREATION TOKENS

    cache_creation_tokens

    Represents input tokens used to create
    prompt-cache entries.

CATEGORY FOUR - CACHE READ TOKENS

    cache_read_tokens

    Represents input tokens retrieved from
    an existing prompt cache.

These categories are maintained separately
because the configured cost per token
may differ among them.


=============================================================================
5. WHAT IS PROMPT CACHING?
=============================================================================

Consider Rex performing inventory investigations
throughout the day.

Its stable instructions may repeatedly include:

    - Rex's business role.
    - General Workforce operating rules.
    - Registered tool definitions.
    - Structured proposal requirements.

These instructions may be identical
across multiple model interactions.

Without prompt caching, repeated input
may incur standard input processing charges.

With supported prompt caching, some repeated
prompt content may be reused from cache.

CONCEPTUAL EXAMPLE:

    First model request:

        Stable instructions are processed.

        A cache entry may be created.

    Subsequent model request:

        Matching reusable instructions may
        be retrieved from the cache.

The model provider can report separate
cache creation and cache read token counts.

IMPORTANT:

    Prompt caching is not the same as
    LangGraph checkpointing.

    Prompt caching concerns reuse of model input.

    LangGraph checkpointing concerns persistence
    of business workflow execution state.


=============================================================================
6. PYTHON IMPORTS
=============================================================================

The module imports:

    from __future__ import annotations

    from dataclasses import dataclass

    from decimal import ROUND_HALF_UP, Decimal

    from typing import Any

FUTURE ANNOTATIONS:

    Supports postponed evaluation
    of type annotations.

DATACLASS:

    Provides automatically generated methods
    for storing structured values.

DECIMAL:

    Supports decimal arithmetic for monetary
    cost calculations.

ROUND_HALF_UP:

    Defines the rounding behavior used
    for calculated model costs.

ANY:

    Allows processing different compatible
    model message objects.


=============================================================================
7. MTOK - ONE MILLION TOKENS
=============================================================================

The module defines:

    MTOK = Decimal(1_000_000)

MTOK stands for:

    Million Tokens.

The underscore in:

    1_000_000

is a Python numeric separator.

It improves readability without
changing the numeric value.

Therefore:

    1_000_000 == 1000000

The constant is stored as Decimal.

BUSINESS PURPOSE:

    Model prices are frequently expressed
    as a charge per one million tokens.

The calculation converts token counts
into fractions of one million tokens
before applying the configured prices.

EXAMPLE:

    100,000 tokens

    Divided by 1,000,000:

        0.1 million tokens

If the configured unit price is:

    $3.00 per million tokens

The calculated charge is:

    0.1 x $3.00 = $0.30


=============================================================================
8. Usage DATACLASS
=============================================================================

The module declares:

    @dataclass(frozen=True)

    class Usage:

The dataclass stores token usage values.

The frozen=True setting makes normal
field reassignment unavailable after creation.

For example:

    usage = Usage(
        input_tokens=1000,
        output_tokens=200
    )

Attempting:

    usage.input_tokens = 500

raises FrozenInstanceError.

BUSINESS PURPOSE:

    Treat captured usage information
    as an immutable accounting value.

TECHNICAL BENEFIT:

    Prevent accidental field reassignment
    during later cost calculations.

IMPORTANT:

    Frozen dataclasses provide field-level
    immutability through normal Python access.

    They are not a database audit mechanism.


=============================================================================
9. Usage FIELDS AND DEFAULT VALUES
=============================================================================

The dataclass defines:

    input_tokens: int = 0

    output_tokens: int = 0

    cache_creation_tokens: int = 0

    cache_read_tokens: int = 0

All four fields default to zero.

EXAMPLE ONE:

    usage = Usage()

    Result:

        Usage(
            input_tokens=0,
            output_tokens=0,
            cache_creation_tokens=0,
            cache_read_tokens=0
        )

EXAMPLE TWO:

    usage = Usage(
        input_tokens=1500,
        output_tokens=350,
        cache_creation_tokens=500,
        cache_read_tokens=2000
    )

BUSINESS SIGNIFICANCE:

    A single Usage object represents
    the token consumption associated
    with one model interaction.


=============================================================================
10. from_message() - EXTRACT TOKEN USAGE
=============================================================================

FUNCTION:

    Usage.from_message(message: Any) -> Usage

PURPOSE:

    Extract token consumption information
    from a LangChain model response.

The method is declared using:

    @staticmethod

This means it can be called directly
on the Usage class.

EXAMPLE:

    usage = Usage.from_message(message)

The method does not require
an existing Usage instance.


=============================================================================
11. STEP ONE - READ LANGCHAIN USAGE METADATA
=============================================================================

The method begins with:

    meta = getattr(
        message,
        "usage_metadata",
        None
    ) or {}

The getattr() function attempts to read
the usage_metadata attribute.

If the attribute is absent or falsey,
an empty dictionary is used.

BUSINESS PURPOSE:

    Avoid errors when a model response
    does not provide usage metadata.

EXAMPLE:

    message.usage_metadata = {
        "input_tokens": 5000,
        "output_tokens": 800
    }

The method retrieves these values.

If usage_metadata is missing:

    meta = {}

Subsequent calculations default to zero.


=============================================================================
12. STEP TWO - READ INPUT TOKEN DETAILS
=============================================================================

The method executes:

    details = meta.get(
        "input_token_details"
    ) or {}

This retrieves a nested dictionary
containing more detailed input token
classification.

Conceptual structure:

    {
        "input_tokens": 5000,
        "output_tokens": 800,
        "input_token_details": {
            "cache_read": 2000,
            "cache_creation": 1000
        }
    }

The method uses this nested dictionary
to distinguish cached from uncached input.


=============================================================================
13. STEP THREE - EXTRACT CACHE READ TOKENS
=============================================================================

The method executes:

    cache_read = int(
        details.get("cache_read") or 0
    )

If cache_read is present:

    Convert it to an integer.

If missing or falsey:

    Use zero.

EXAMPLE:

    details = {
        "cache_read": 2000
    }

RESULT:

    cache_read = 2000

BUSINESS PURPOSE:

    Track input tokens reported as
    retrieved from the prompt cache.


=============================================================================
14. STEP FOUR - EXTRACT CACHE CREATION TOKENS
=============================================================================

The method contains:

    cache_write = (
        int(details.get("cache_creation") or 0)
        or
        (
            int(details.get("ephemeral_5m_input_tokens") or 0)
            +
            int(details.get("ephemeral_1h_input_tokens") or 0)
        )
    )

This supports two different metadata representations.

FORMAT A - AGGREGATED CACHE CREATION

    cache_creation

FORMAT B - CACHE CREATION BY TTL

    ephemeral_5m_input_tokens

    ephemeral_1h_input_tokens

TTL means:

    Time To Live.

The second representation separates cache
creation according to cache-duration categories.

The expression first checks:

    cache_creation

If it produces a nonzero integer,
that value is used.

Otherwise, the method adds:

    ephemeral_5m_input_tokens
    +
    ephemeral_1h_input_tokens

EXAMPLE:

    details = {
        "cache_creation": 0,
        "ephemeral_5m_input_tokens": 1200,
        "ephemeral_1h_input_tokens": 800
    }

RESULT:

    cache_write = 2000

IMPORTANT:

    The current Usage class combines
    both cache creation TTL categories
    into one cache_creation_tokens value.

    It does not separately retain 5-minute
    and 1-hour cache creation counts.

    The cost() method consequently applies
    one configured cache-write rate to
    the combined count.


=============================================================================
15. STEP FIVE - EXTRACT TOTAL INPUT TOKENS
=============================================================================

The method executes:

    total_in = int(
        meta.get("input_tokens") or 0
    )

The code assumes LangChain input_tokens
represents the total prompt token count,
including:

    - Uncached input.
    - Cache creation.
    - Cache reads.

The next step separates the uncached portion.

IMPORTANT:

    This assumption follows the metadata
    convention described in the source code.

    Accuracy depends on the model integration
    continuing to report compatible values.


=============================================================================
16. STEP SIX - CALCULATE UNCACHED INPUT
=============================================================================

The method constructs:

    max(
        total_in - cache_read - cache_write,
        0
    )

BUSINESS FORMULA:

    Uncached Input Tokens

        = Total Input Tokens
          - Cache Read Tokens
          - Cache Creation Tokens

The max(..., 0) expression ensures
the calculated value is not negative.

EXAMPLE:

    Total input tokens:
        10,000

    Cache read tokens:
         4,000

    Cache creation tokens:
         2,000

    Uncached input:

        10,000 - 4,000 - 2,000

        = 4,000

EXAMPLE WITH INCONSISTENT METADATA:

    Total input:
        1000

    Cache read:
        1500

    Cache creation:
        500

    Calculation:

        1000 - 1500 - 500 = -1000

The method returns:

    max(-1000, 0) = 0

IMPORTANT:

    This prevents a negative uncached count.

    It does not verify or correct
    inconsistent provider metadata.

    The reported cache categories may still
    exceed the reported total input count.


=============================================================================
17. STEP SEVEN - CONSTRUCT Usage
=============================================================================

The method returns:

    Usage(
        uncached_input,
        output_tokens,
        cache_write,
        cache_read
    )

The output token count comes from:

    int(meta.get("output_tokens") or 0)

EXAMPLE METADATA:

    {
        "input_tokens": 10000,
        "output_tokens": 800,
        "input_token_details": {
            "cache_read": 4000,
            "cache_creation": 2000
        }
    }

RESULT:

    Usage(
        input_tokens=4000,
        output_tokens=800,
        cache_creation_tokens=2000,
        cache_read_tokens=4000
    )

The resulting Usage object contains
the four token accounting categories.


=============================================================================
18. cost() - CALCULATE ESTIMATED MODEL COST
=============================================================================

FUNCTION:

    usage.cost(cfg) -> Decimal

PURPOSE:

    Calculate the estimated monetary cost
    of a model interaction using the
    configured price for each token category.

The calculation uses:

    PRICE_INPUT_PER_MTOK

    PRICE_OUTPUT_PER_MTOK

    PRICE_CACHE_WRITE_PER_MTOK

    PRICE_CACHE_READ_PER_MTOK

All four values are supplied
by the application's configuration.

IMPORTANT:

    These are application-configured prices.

    The method does not contact Anthropic
    to retrieve current prices.


=============================================================================
19. THE COST CALCULATION FORMULA
=============================================================================

The formula is:

    Estimated Cost USD

      = (
          Uncached Input Tokens x Input Price
          +
          Output Tokens x Output Price
          +
          Cache Creation Tokens x Cache Write Price
          +
          Cache Read Tokens x Cache Read Price
        )
        ------------------------------------------------
                    1,000,000

Every price in this formula represents
a configured cost per million tokens.

The method performs the calculation
using Decimal arithmetic.

This avoids introducing ordinary
binary floating-point arithmetic
into the cost calculation.


=============================================================================
20. COMPLETE NUMERIC COST EXAMPLE
=============================================================================

Assume the following ILLUSTRATIVE prices.

These are example configuration values,
not a statement of current Anthropic pricing.

    Input price:
        $3.00 per million tokens.

    Output price:
        $15.00 per million tokens.

    Cache creation price:
        $3.75 per million tokens.

    Cache read price:
        $0.30 per million tokens.

Assume one model interaction reports:

    Uncached input:
        4,000 tokens.

    Output:
        800 tokens.

    Cache creation:
        2,000 tokens.

    Cache read:
        4,000 tokens.

CALCULATE INPUT COST:

    4,000 x $3.00 / 1,000,000

        = $0.012000

CALCULATE OUTPUT COST:

    800 x $15.00 / 1,000,000

        = $0.012000

CALCULATE CACHE CREATION COST:

    2,000 x $3.75 / 1,000,000

        = $0.007500

CALCULATE CACHE READ COST:

    4,000 x $0.30 / 1,000,000

        = $0.001200

TOTAL:

    $0.012000
  + $0.012000
  + $0.007500
  + $0.001200

    = $0.032700

RETURN VALUE:

    Decimal("0.032700")

This represents approximately 3.27 cents
for the illustrative model interaction.


=============================================================================
21. WHY COST IS ROUNDED TO SIX DECIMAL PLACES
=============================================================================

The cost() method ends with:

    value.quantize(
        Decimal("0.000001"),
        rounding=ROUND_HALF_UP
    )

This rounds the estimated cost
to six decimal places.

EXAMPLE:

    Calculated cost:

        Decimal("0.0327004")

    Returned cost:

        Decimal("0.032700")

ANOTHER EXAMPLE:

    Calculated cost:

        Decimal("0.0327005")

    Returned cost:

        Decimal("0.032701")

BUSINESS PURPOSE:

    AI interactions can cost fractions
    of one cent.

    Rounding every call directly
    to two decimal places would
    lose useful accounting precision.

Six decimal places allow
small per-call costs to be retained
for later aggregation.

IMPORTANT:

    Rounding each call before aggregation
    can still introduce small differences
    compared with rounding only after
    summing unrounded costs.


=============================================================================
22. EXAMPLE PYTHON FUNCTION CALLS
=============================================================================

EXAMPLE ONE - CONSTRUCT USAGE DIRECTLY

    usage = Usage(
        input_tokens=4000,
        output_tokens=800,
        cache_creation_tokens=2000,
        cache_read_tokens=4000
    )

EXAMPLE TWO - CALCULATE COST

    estimated_cost = usage.cost(cfg)

    Assuming the illustrative rates above:

        Decimal("0.032700")

EXAMPLE THREE - NO TOKEN USAGE

    usage = Usage()

    estimated_cost = usage.cost(cfg)

    Expected result with valid rates:

        Decimal("0.000000")

EXAMPLE FOUR - EXTRACT FROM MODEL MESSAGE

    usage = Usage.from_message(message)

    This reads LangChain's usage_metadata.

EXAMPLE FIVE - ACCESS TOKEN COUNTS

    usage.input_tokens

    usage.output_tokens

    usage.cache_creation_tokens

    usage.cache_read_tokens


=============================================================================
23. __add__() - COMBINE TOKEN USAGE
=============================================================================

The Usage class implements:

    def __add__(
        self,
        other: "Usage"
    ) -> "Usage":

This is a Python special method.

It defines how two Usage objects
are combined using the + operator.

Each token category is added separately.

EXAMPLE:

    first = Usage(
        input_tokens=1000,
        output_tokens=200,
        cache_creation_tokens=500,
        cache_read_tokens=1000
    )

    second = Usage(
        input_tokens=2000,
        output_tokens=400,
        cache_creation_tokens=0,
        cache_read_tokens=1500
    )

    combined = first + second

RESULT:

    Usage(
        input_tokens=3000,
        output_tokens=600,
        cache_creation_tokens=500,
        cache_read_tokens=2500
    )

BUSINESS PURPOSE:

    Combine usage from multiple model
    interactions into a single total.

For example:

    Rex investigates inventory
    over several Claude rounds.

Each round produces a Usage object.

These objects can be combined
to calculate aggregate token consumption.

IMPORTANT:

    __add__() combines token counts only.

    It does not calculate monetary cost.

    The method expects another object
    with the required Usage attributes.

    It does not explicitly implement
    type checking or NotImplemented handling.


=============================================================================
24. as_dict() - CONVERT USAGE INTO A DICTIONARY
=============================================================================

FUNCTION:

    usage.as_dict() -> dict[str, int]

PURPOSE:

    Convert Usage into a plain
    Python dictionary.

EXAMPLE:

    usage = Usage(
        input_tokens=4000,
        output_tokens=800,
        cache_creation_tokens=2000,
        cache_read_tokens=4000
    )

    usage.as_dict()

RETURNS:

    {
        "input_tokens": 4000,
        "output_tokens": 800,
        "cache_creation_tokens": 2000,
        "cache_read_tokens": 4000
    }

BUSINESS PURPOSE:

    Provide a simple data structure
    for reporting, serialization,
    or API responses.

IMPORTANT:

    as_dict() does not include
    the calculated monetary cost.

    Cost must be calculated separately
    using usage.cost(cfg).


=============================================================================
25. HOW graph.py USES Usage
=============================================================================

The agent node in graph.py invokes Claude.

After receiving the model response,
it executes:

    usage = Usage.from_message(message)

The Usage object is then used
to calculate the estimated charge.

The graph records this information
through Store.

CONCEPTUAL PROCESS:

    Claude Messages API
            |
            v
    LangChain AIMessage
            |
            v
    usage_metadata
            |
            v
    Usage.from_message()
            |
            v
    Usage Object
            |
            +-------------------+
            |                   |
            v                   v
    Token Counts          usage.cost(cfg)
            |                   |
            +---------+---------+
                      |
                      v
                 Store.usage()
                      |
                      v
               MySQL llm_usage

The graph also records model latency
and response metadata.

IMPORTANT:

    Usage is responsible for interpreting
    token counts and calculating cost.

    Store is responsible for persistence.

    graph.py coordinates these operations.


=============================================================================
26. HOW store.py PERSISTS MODEL COSTS
=============================================================================

Store.usage() writes the information
into the llm_usage table.

The stored values include:

    run_id

    employee_code

    model

    round_no

    input_tokens

    output_tokens

    cache_creation_tokens

    cache_read_tokens

    cost_usd

    stop_reason

    request_id

    latency_ms

BUSINESS SIGNIFICANCE:

    This allows the organization
    to associate model consumption
    with specific AI employees
    and workflow executions.

EXAMPLE:

    Employee:
        Rex

    Run:
        125

    Model:
        Configured Anthropic model.

    Round:
        3

    Estimated cost:
        $0.032700

Management reports can aggregate
these records across runs or employees.


=============================================================================
27. COMPLETE BUSINESS EXAMPLE - REX INVESTIGATES INVENTORY
=============================================================================

Assume Rex begins an inventory replenishment run.

STEP 1 - PREPARE WORKLIST

    Rex collects inventory facts
    using deterministic ERP queries.

    No Claude usage is generated
    by this preparation itself.

STEP 2 - FIRST CLAUDE REQUEST

    Claude receives:

        Rex's instructions.

        Inventory worklist.

        Registered tool definitions.

    Claude requests stock information.

    The response includes usage metadata.

    Usage.from_message() extracts token counts.

STEP 3 - TOOL EXECUTION

    The Workforce Engine executes
    stock_on_hand through executor.py.

    The ERP responds with inventory data.

    This tool execution is not itself
    an Anthropic model invocation.

STEP 4 - SECOND CLAUDE REQUEST

    Claude receives the tool result.

    It requests price_history.

    The second model response produces
    another Usage object.

STEP 5 - THIRD CLAUDE REQUEST

    Claude reviews purchase history.

    It submits a structured proposal.

    Another Usage object is recorded.

STEP 6 - COST ACCOUNTING

    The Workforce has three Usage
    records associated with the run.

STEP 7 - PERSISTENCE

    graph.py calls Store.usage()
    after each model response.

STEP 8 - BUSINESS REPORTING

    The organization can sum costs
    associated with Rex's run.

IMPORTANT:

    The model processing cost is distinct
    from other infrastructure expenses,
    such as database, network, or ERP
    compute costs.


=============================================================================
28. PROMPT CACHING AND OPERATING ECONOMICS
=============================================================================

Prompt caching may be useful for enterprise
AI employees because their instructions
and tool definitions are often stable.

For example:

    Rex may run many times per day.

    Its business role remains similar.

    Its shared Workforce instructions
    are reused.

    Its tool definitions remain stable.

If the provider recognizes eligible
repeated prompt content, cache reads
may be reported.

The Usage class records cache reads
separately from uncached input.

This makes it possible to estimate
their financial impact using
configured pricing.

IMPORTANT:

    Prompt-cache benefits depend on:

        - Model and provider support.
        - Cache eligibility.
        - Matching prompt content.
        - Cache expiration behavior.
        - Configured pricing.

The Usage class does not itself
create or control prompt-cache entries.

That behavior is configured in
the model interaction layer.


=============================================================================
29. IMPORTANT TECHNICAL CHARACTERISTICS
=============================================================================

A. IMMUTABLE USAGE RECORD

    The Usage dataclass is frozen.

B. ZERO DEFAULT VALUES

    All token categories default to zero.

C. STATIC FACTORY METHOD

    from_message() can be called
    directly on the Usage class.

D. LANGCHAIN METADATA DEPENDENCY

    Token extraction depends on
    usage_metadata field names.

E. CACHE READ SUPPORT

    cache_read tokens are extracted
    from input_token_details.

F. CACHE WRITE COMPATIBILITY

    Both aggregate cache_creation
    and TTL-specific fields are supported.

G. CACHE TTL AGGREGATION

    Five-minute and one-hour cache creation
    counts are combined into one category.

H. UNCACHED TOKEN NORMALIZATION

    Uncached input is calculated by
    subtracting cache counts from total input.

I. NONNEGATIVE UNCACHED INPUT

    max(..., 0) prevents a negative
    uncached input count.

J. DECIMAL COST ARITHMETIC

    Cost calculation uses Decimal.

K. SIX-DECIMAL COST PRECISION

    Calculated cost is rounded to
    0.000001 USD.

L. USER-CONFIGURED TOKEN PRICES

    The module does not retrieve live
    provider pricing.

M. ADDITIVE TOKEN ACCOUNTING

    Usage objects can be combined
    using the + operator.

N. DICTIONARY SERIALIZATION

    as_dict() exposes the four
    token categories as integers.

O. NO DATABASE ACCESS

    Usage itself does not persist
    token records.

P. NO MODEL INVOCATION

    Usage does not call Anthropic.


=============================================================================
30. LIMITATIONS AND FINANCIAL GOVERNANCE CONSIDERATIONS
=============================================================================

A. ESTIMATED COST, NOT AN INVOICE

    The calculated cost depends on
    configured prices and reported usage.

    It should not automatically be treated
    as the provider's final billed amount.

B. MODEL-SPECIFIC PRICING

    Different Anthropic models may have
    different token prices.

    The configuration must match
    the model being used.

C. PRICING CHANGES

    Updating the provider's prices does
    not automatically update cfg.

D. CACHE WRITE PRICING

    The current implementation uses one
    PRICE_CACHE_WRITE_PER_MTOK value.

    If different cache TTL categories
    have different prices, the combined
    cache-write calculation may not
    reproduce the provider's exact bill.

E. METADATA COMPATIBILITY

    LangChain or provider changes may
    affect reported metadata fields.

F. MISSING METADATA

    Missing usage information is
    interpreted as zero usage.

    That does not prove that an
    API interaction incurred no charge.

G. INVALID METADATA

    The implementation does not perform
    comprehensive validation of token counts.

    Unexpected nonnumeric values may
    cause conversion errors.

H. NO AUTOMATIC PRICE VERIFICATION

    The module does not contact
    Anthropic billing services.

I. NO INFRASTRUCTURE COST ACCOUNTING

    The module does not include
    database, compute, storage,
    networking, or support costs.

J. NO BUDGET ENFORCEMENT

    usage.py measures cost.

    It does not stop a run when a
    financial spending threshold
    is exceeded.

K. ROUNDING DIFFERENCES

    Per-call cost rounding may produce
    small differences from aggregate
    unrounded calculations.


=============================================================================
31. FUNCTIONAL RESPONSIBILITY MATRIX
=============================================================================

Component / Method          Responsibility
-----------------------------------------------------------------------------
MTOK                        Decimal representation
                            of one million tokens.

Usage                       Immutable token-accounting
                            value object.

Usage.from_message()        Extract and normalize
                            LangChain usage metadata.

Usage.cost()                Calculate estimated
                            model processing cost.

Usage.__add__()             Combine token counts.

Usage.as_dict()             Convert token counts
                            into a dictionary.

graph.py                    Capture model responses
                            and invoke Usage methods.

store.py                    Persist model usage
                            and estimated costs.

llm_usage table             Store per-model-call
                            operational accounting.


=============================================================================
32. FINAL FUNCTIONAL AND ARCHITECTURAL SUMMARY
=============================================================================

usage.py provides the token consumption
and model cost accounting functionality
of the Enterprise AI Workforce.

It enables the application to:

    1. Extract token usage from
       LangChain model responses.

    2. Separate uncached input,
       output, cache creation,
       and cache read tokens.

    3. Support multiple cache creation
       metadata formats.

    4. Calculate estimated model cost
       using configured token prices.

    5. Retain cost precision for
       small model interactions.

    6. Combine usage across
       multiple model requests.

    7. Expose token counts in a
       dictionary representation.

BUSINESS BENEFIT:

    Enables management to understand
    the operating costs of digital
    AI employees.

    Supports cost comparisons across
    employees, runs, and business processes.

TECHNICAL BENEFIT:

    Separates token accounting from
    model invocation and database persistence.

ENTERPRISE AGENTIC AI DESIGN PRINCIPLE:

    AI employees should be measurable
    not only by what they accomplish,
    but also by the resources they consume.

    A responsibly designed Enterprise AI Workforce
    should maintain visibility into:

        - Model usage.
        - Estimated execution costs.
        - Prompt-cache utilization.
        - Business action outcomes.
        - Human approval requirements.
        - Operational value generated.

    The model performs reasoning.

    The graph coordinates the workflow.

    Usage measures model consumption.

    Store records the accounting information.

    Business reporting evaluates the value.

=============================================================================
"""

@dataclass(frozen=True)
class Usage:
    input_tokens: int = 0            # uncached input
    output_tokens: int = 0
    cache_creation_tokens: int = 0
    cache_read_tokens: int = 0

    @staticmethod
    def from_message(message: Any) -> "Usage":
        meta = getattr(message, "usage_metadata", None) or {}
        details = meta.get("input_token_details") or {}
        cache_read = int(details.get("cache_read") or 0)
        # newer responses split cache writes by TTL (ephemeral_5m / ephemeral_1h) and LangChain then zeroes "cache_creation"
        cache_write = int(details.get("cache_creation") or 0) or (
            int(details.get("ephemeral_5m_input_tokens") or 0) + int(details.get("ephemeral_1h_input_tokens") or 0))
        # LangChain reports input_tokens as the total prompt (uncached + cache write + cache read)
        total_in = int(meta.get("input_tokens") or 0)
        return Usage(max(total_in - cache_read - cache_write, 0), int(meta.get("output_tokens") or 0), cache_write, cache_read)

    def cost(self, cfg) -> Decimal:
        value = (Decimal(self.input_tokens) * cfg.PRICE_INPUT_PER_MTOK
                 + Decimal(self.output_tokens) * cfg.PRICE_OUTPUT_PER_MTOK
                 + Decimal(self.cache_creation_tokens) * cfg.PRICE_CACHE_WRITE_PER_MTOK
                 + Decimal(self.cache_read_tokens) * cfg.PRICE_CACHE_READ_PER_MTOK) / MTOK
        return value.quantize(Decimal("0.000001"), rounding=ROUND_HALF_UP)

    def __add__(self, other: "Usage") -> "Usage":
        return Usage(self.input_tokens + other.input_tokens, self.output_tokens + other.output_tokens,
                     self.cache_creation_tokens + other.cache_creation_tokens, self.cache_read_tokens + other.cache_read_tokens)

    def as_dict(self) -> dict[str, int]:
        return {"input_tokens": self.input_tokens, "output_tokens": self.output_tokens,
                "cache_creation_tokens": self.cache_creation_tokens, "cache_read_tokens": self.cache_read_tokens}
