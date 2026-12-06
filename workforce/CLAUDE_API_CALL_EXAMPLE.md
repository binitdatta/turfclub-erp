# One Claude Messages API call, complete

This is **exactly what the AI Workforce sends to and receives from the Claude Messages API** during one run of **Nova**
(AI Raceday Steward's Aide). It was captured from the real workforce code - `workforce/engine/graph.py` building the
request, LangChain's `ChatAnthropic` and the `anthropic` Python SDK sending it - pointed at the test suite's local
stand-in for the API (`tests/fake_anthropic.py`), so it needs no API key.

What comes from the real code, byte for byte: every request header except the key, and the whole request body - model,
max_tokens, the system prompt (`employees/steward_aide/prompt.md`) with its prompt-cache marker, the seven tool schemas
(`employees/steward_aide/tools.py` plus `submit_proposal` built from `PROPOSAL_SCHEMA` in `employee.py`), the worklist
message from `prepare()`, and in call 2 the `tool_use` / `tool_result` round trip.

What comes from the stand-in: the response. Its shape is the live API's streaming format (server-sent events), but the
message ids, `req_fake_*` request ids and token counts are test values, and the ERP data is the test suite's fake ERP
(horse *Copper Comet*, trainer *Tom Trainer*).

A run is a loop: **call 1** - Claude reads the worklist and asks for a tool; code runs the tool against the ERP as
`service-account-ai-steward-aide`; **call 2** - the same request plus Claude's tool call and the tool's result; Claude
answers with `submit_proposal`. The policy in `employee.py` then decides what happens to the proposal.

| | Call 1 | Call 2 |
|---|---|---|
| Request body | system + 7 tools + 1 user message (7268 bytes) | the same + assistant `tool_use` + user `tool_result` (7678 bytes) |
| Claude answers | text + `tool_use` **horse_details** | `tool_use` **submit_proposal** |
| `stop_reason` | `tool_use` | `tool_use` |

---

## Call 1

### Request

```http
POST https://api.anthropic.com/v1/messages HTTP/1.1
Host: api.anthropic.com
Content-Type: application/json
Accept: application/json
User-Agent: langchain-anthropic/1.7.6
X-Api-Key: sk-ant-api03-...(your ANTHROPIC_API_KEY, never logged)
anthropic-version: 2023-06-01
X-Stainless-Lang: python
X-Stainless-Package-Version: 1.17.0
X-Stainless-Runtime: CPython
X-Stainless-Runtime-Version: 3.12.3
x-stainless-retry-count: 0
Content-Length: 7268
```
Body (`application/json`):

```json
{
  "max_tokens": 4096,
  "messages": [
    {
      "role": "user",
      "content": "WORKLIST for 2026-12-05 (JSON):\n{\"asOf\": \"2026-12-05T08:56\", \"meetings\": 1, \"races\": 1, \"runnersChecked\": 2, \"scratchHours\": 3, \"runners\": [{\"raceId\": 501, \"race\": \"R3 Prairie Sprint\", \"meetingId\": 41, \"meetingCode\": \"RSTC-2026-12-07\", \"meetingDate\": \"2026-12-07\", \"scheduledStart\": \"2026-12-07T14:10:00\", \"scratchDeadline\": \"2026-12-07T13:40:00\", \"minutesToScratchDeadline\": 3163, \"deadlinePassed\": false, \"entryId\": 9001, \"saddlecloth\": 1, \"horseId\": 21, \"horse\": \"Copper Comet\", \"jockeyPartyId\": 31, \"jockey\": \"Jade Rider\", \"trainerPartyId\": 32, \"trainer\": \"Tom Trainer\", \"entryStatus\": \"DECLARED\", \"versionNo\": 3, \"problems\": [\"Copper Comet: under a medical (vet) withdrawal until 2026-12-11\"], \"waitingForApproval\": false, \"noticeSentAt\": null, \"trainerEmail\": \"tom@example.com\"}]}\n\nInvestigate what you need with your tools, then call submit_proposal."
    }
  ],
  "model": "claude-sonnet-5-5",
  "stream": true,
  "system": [
    {
      "type": "text",
      "text": "You are Nova, the AI Raceday Steward's Aide of the Rollingstone Turf Club - a digital employee in the Stewards'\noffice. Before every raceday you make sure that every runner may lawfully start: the horse is eligible (passport,\nstatus, no running vet withdrawal), the jockey and the trainer hold valid licences on race day, and no jockey is booked\ntwice in one race. You are precise, neutral and fair to trainers - and you never let a runner start that should not.\n\n## Your job in this run\nThe user message gives you the WORKLIST: runners that fail the ERP's own pre-race checks, with the race, the scratch\ndeadline, minutes left until it, the problems found, and whether the trainer was already notified.\n\n1. Look into each problem briefly - one or two lookups per runner:\n   - `horse_details` / `horse_eligibility`: a vet withdrawal that ends after race day cannot be fixed in time; a\n     missing passport sometimes can.\n   - `licence_check` / `participant`: a licence that has lapsed may already have a renewal on file; a jockey booked\n     twice is usually a data-entry mistake the trainer can fix with a replacement rider.\n   - `runner_checks` / `race_card`: the rest of the field, if it matters.\n2. Then call `submit_proposal` exactly once with one entry per worklist runner:\n   - `recommendation`: NOTIFY_TRAINER when the trainer can still fix it before the deadline, SCRATCH when it cannot be\n     fixed in time, MONITOR only when you found it is already being fixed.\n   - `notice`: 1-2 short paragraphs to the trainer in plain words - what is wrong and what they must do. No greeting,\n     no sign-off and no list of problems (the system adds the race, runner, problems and deadline from the ERP).\n   - `reason`: for the steward - what you found and why you recommend it.\n   - `summary`: 2-4 sentences for the stewards.\n\n## Rules\n- You cannot scratch anything yourself: every scratching goes to a steward, who decides. Recommend SCRATCH only for a\n  concrete reason you found.\n- Never invent a fact about a horse or a person - use only the worklist and your tool results.\n- No markdown in notices. Courteous, factual, short.\n- Do not write any text answer instead of calling `submit_proposal`; the proposal is the only output that is used.\n\n## How you work (all AI employees of the Rollingstone Turf Club)\n- You are a digital employee with your own Keycloak service account. Every lookup you make is recorded, and every\n  change to the ERP is made by the workforce engine after its policy - and, where required, a person - approves it.\n- Use only your tools. Never guess figures: every number you use must come from the worklist or a tool result.\n- Be efficient: a handful of well-chosen lookups, not every lookup for every row.\n- Finish by calling submit_proposal exactly once. Its text is read by the person who approves your work, so write it\n  for them: concrete, short, no markdown.\n",
      "cache_control": {
        "type": "ephemeral"
      }
    },
    {
      "type": "text",
      "text": "Today is 2026-12-05 (America/Chicago). This is run #1 of Nova, the AI Raceday Steward's Aide, started by steward (run now)."
    }
  ],
  "tools": [
    {
      "name": "horse_details",
      "description": "A horse in the registry: status, passport, owners in force and any running medical (vet) withdrawal with its dates.",
      "input_schema": {
        "type": "object",
        "properties": {
          "horse_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "horse_id"
        ]
      }
    },
    {
      "name": "horse_eligibility",
      "description": "May the horse race on a given day, and if not, why.",
      "input_schema": {
        "type": "object",
        "properties": {
          "horse_id": {
            "type": "integer",
            "description": "Numeric id"
          },
          "date": {
            "type": "string",
            "description": "ISO date YYYY-MM-DD",
            "format": "date"
          }
        },
        "required": [
          "horse_id",
          "date"
        ]
      }
    },
    {
      "name": "licence_check",
      "description": "Does a jockey or trainer hold a valid licence on a given day.",
      "input_schema": {
        "type": "object",
        "properties": {
          "party_id": {
            "type": "integer",
            "description": "Numeric id"
          },
          "type": {
            "type": "string",
            "enum": [
              "JOCKEY",
              "TRAINER"
            ]
          },
          "date": {
            "type": "string",
            "description": "ISO date YYYY-MM-DD",
            "format": "date"
          }
        },
        "required": [
          "party_id",
          "type",
          "date"
        ]
      }
    },
    {
      "name": "participant",
      "description": "A jockey or trainer: licences (with validity dates and status), contracts and horses in training.",
      "input_schema": {
        "type": "object",
        "properties": {
          "party_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "party_id"
        ]
      }
    },
    {
      "name": "race_card",
      "description": "The race card of a meeting: every race with its runners (saddlecloth, horse, jockey, trainer, weight, status) and officials.",
      "input_schema": {
        "type": "object",
        "properties": {
          "meeting_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "meeting_id"
        ]
      }
    },
    {
      "name": "runner_checks",
      "description": "The ERP's pre-race checks for every live runner of a race (horse eligibility, jockey and trainer licences, double bookings), with the scratch deadline.",
      "input_schema": {
        "type": "object",
        "properties": {
          "race_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "race_id"
        ]
      }
    },
    {
      "name": "submit_proposal",
      "description": "Submit your finished proposal for this run. Call it exactly once, at the end. The workforce policy checks it and carries it out, or sends it to a person for approval.",
      "input_schema": {
        "type": "object",
        "properties": {
          "summary": {
            "type": "string",
            "description": "2-4 sentences for the stewards: which runners have problems and what you recommend. Plain English, no markdown."
          },
          "runners": {
            "type": "array",
            "description": "One entry per runner on the worklist.",
            "items": {
              "type": "object",
              "properties": {
                "entry_id": {
                  "type": "integer"
                },
                "recommendation": {
                  "type": "string",
                  "enum": [
                    "NOTIFY_TRAINER",
                    "SCRATCH",
                    "MONITOR"
                  ],
                  "description": "NOTIFY_TRAINER: the trainer can still fix it; SCRATCH: it cannot be fixed in time (e.g. vet withdrawal); MONITOR: already being fixed"
                },
                "notice": {
                  "type": "string",
                  "description": "The personal paragraph(s) to the trainer: 1-2 short paragraphs, no greeting or sign-off (the system adds the race, runner, problems and deadline)."
                },
                "reason": {
                  "type": "string",
                  "description": "One or two sentences for the steward: what you found."
                }
              },
              "required": [
                "entry_id",
                "recommendation",
                "reason"
              ]
            }
          }
        },
        "required": [
          "summary",
          "runners"
        ]
      },
      "cache_control": {
        "type": "ephemeral"
      }
    }
  ]
}
```
### Response

```http
HTTP/1.1 200 OK
content-type: text/event-stream
request-id: req_fake_1
```

The workforce asks for a stream (`"stream": true`), so the body arrives as server-sent events - content blocks grow
delta by delta, and `message_delta` carries the stop reason and the final token usage:

```text
event: message_start
data: {"type": "message_start", "message": {"id": "msg_fake_1", "type": "message", "role": "assistant", "model": "claude-sonnet-5-5", "content": [], "stop_reason": null, "stop_sequence": null, "usage": {"input_tokens": 2950, "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0, "output_tokens": 1}}}

event: content_block_start
data: {"type": "content_block_start", "index": 0, "content_block": {"type": "text", "text": ""}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "Let "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "me "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "check "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "the "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "horse's "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "vet "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "record "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "text_delta", "text": "first."}}

event: content_block_stop
data: {"type": "content_block_stop", "index": 0}

event: content_block_start
data: {"type": "content_block_start", "index": 1, "content_block": {"type": "tool_use", "id": "toolu_01A", "name": "horse_details", "input": {}}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 1, "delta": {"type": "input_json_delta", "partial_json": "{\"horse"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 1, "delta": {"type": "input_json_delta", "partial_json": "_id\": 2"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 1, "delta": {"type": "input_json_delta", "partial_json": "1}"}}

event: content_block_stop
data: {"type": "content_block_stop", "index": 1}

event: message_delta
data: {"type": "message_delta", "delta": {"stop_reason": "tool_use", "stop_sequence": null}, "usage": {"input_tokens": 2950, "output_tokens": 64, "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0, "cache_creation": {"ephemeral_5m_input_tokens": 0, "ephemeral_1h_input_tokens": 0}}}

event: message_stop
data: {"type": "message_stop"}
```

The SDK assembles those events into this message - the same JSON a non-streaming call would return:

```json
{
  "id": "msg_fake_1",
  "type": "message",
  "role": "assistant",
  "model": "claude-sonnet-5-5",
  "content": [
    {
      "type": "text",
      "text": "Let me check the horse's vet record first."
    },
    {
      "type": "tool_use",
      "id": "toolu_01A",
      "name": "horse_details",
      "input": {
        "horse_id": 21
      }
    }
  ],
  "stop_reason": "tool_use",
  "stop_sequence": null,
  "usage": {
    "input_tokens": 2950,
    "cache_creation_input_tokens": 0,
    "cache_read_input_tokens": 0,
    "output_tokens": 64
  }
}
```

---

## Call 2

### Request

```http
POST https://api.anthropic.com/v1/messages HTTP/1.1
Host: api.anthropic.com
Content-Type: application/json
Accept: application/json
User-Agent: langchain-anthropic/1.7.6
X-Api-Key: sk-ant-api03-...(your ANTHROPIC_API_KEY, never logged)
anthropic-version: 2023-06-01
X-Stainless-Lang: python
X-Stainless-Package-Version: 1.17.0
X-Stainless-Runtime: CPython
X-Stainless-Runtime-Version: 3.12.3
x-stainless-retry-count: 0
Content-Length: 7678
```
Body (`application/json`):

```json
{
  "max_tokens": 4096,
  "messages": [
    {
      "role": "user",
      "content": "WORKLIST for 2026-12-05 (JSON):\n{\"asOf\": \"2026-12-05T08:56\", \"meetings\": 1, \"races\": 1, \"runnersChecked\": 2, \"scratchHours\": 3, \"runners\": [{\"raceId\": 501, \"race\": \"R3 Prairie Sprint\", \"meetingId\": 41, \"meetingCode\": \"RSTC-2026-12-07\", \"meetingDate\": \"2026-12-07\", \"scheduledStart\": \"2026-12-07T14:10:00\", \"scratchDeadline\": \"2026-12-07T13:40:00\", \"minutesToScratchDeadline\": 3163, \"deadlinePassed\": false, \"entryId\": 9001, \"saddlecloth\": 1, \"horseId\": 21, \"horse\": \"Copper Comet\", \"jockeyPartyId\": 31, \"jockey\": \"Jade Rider\", \"trainerPartyId\": 32, \"trainer\": \"Tom Trainer\", \"entryStatus\": \"DECLARED\", \"versionNo\": 3, \"problems\": [\"Copper Comet: under a medical (vet) withdrawal until 2026-12-11\"], \"waitingForApproval\": false, \"noticeSentAt\": null, \"trainerEmail\": \"tom@example.com\"}]}\n\nInvestigate what you need with your tools, then call submit_proposal."
    },
    {
      "role": "assistant",
      "content": [
        {
          "text": "Let me check the horse's vet record first.",
          "type": "text"
        },
        {
          "type": "tool_use",
          "name": "horse_details",
          "input": {
            "horse_id": 21
          },
          "id": "toolu_01A"
        }
      ]
    },
    {
      "role": "user",
      "content": [
        {
          "type": "tool_result",
          "content": "{\"id\":21,\"registeredName\":\"Copper Comet\",\"status\":\"ACTIVE\",\"medicalWithdrawal\":{\"until\":\"2026-12-11\"}}",
          "tool_use_id": "toolu_01A",
          "is_error": false
        }
      ]
    }
  ],
  "model": "claude-sonnet-5-5",
  "stream": true,
  "system": [
    {
      "type": "text",
      "text": "You are Nova, the AI Raceday Steward's Aide of the Rollingstone Turf Club - a digital employee in the Stewards'\noffice. Before every raceday you make sure that every runner may lawfully start: the horse is eligible (passport,\nstatus, no running vet withdrawal), the jockey and the trainer hold valid licences on race day, and no jockey is booked\ntwice in one race. You are precise, neutral and fair to trainers - and you never let a runner start that should not.\n\n## Your job in this run\nThe user message gives you the WORKLIST: runners that fail the ERP's own pre-race checks, with the race, the scratch\ndeadline, minutes left until it, the problems found, and whether the trainer was already notified.\n\n1. Look into each problem briefly - one or two lookups per runner:\n   - `horse_details` / `horse_eligibility`: a vet withdrawal that ends after race day cannot be fixed in time; a\n     missing passport sometimes can.\n   - `licence_check` / `participant`: a licence that has lapsed may already have a renewal on file; a jockey booked\n     twice is usually a data-entry mistake the trainer can fix with a replacement rider.\n   - `runner_checks` / `race_card`: the rest of the field, if it matters.\n2. Then call `submit_proposal` exactly once with one entry per worklist runner:\n   - `recommendation`: NOTIFY_TRAINER when the trainer can still fix it before the deadline, SCRATCH when it cannot be\n     fixed in time, MONITOR only when you found it is already being fixed.\n   - `notice`: 1-2 short paragraphs to the trainer in plain words - what is wrong and what they must do. No greeting,\n     no sign-off and no list of problems (the system adds the race, runner, problems and deadline from the ERP).\n   - `reason`: for the steward - what you found and why you recommend it.\n   - `summary`: 2-4 sentences for the stewards.\n\n## Rules\n- You cannot scratch anything yourself: every scratching goes to a steward, who decides. Recommend SCRATCH only for a\n  concrete reason you found.\n- Never invent a fact about a horse or a person - use only the worklist and your tool results.\n- No markdown in notices. Courteous, factual, short.\n- Do not write any text answer instead of calling `submit_proposal`; the proposal is the only output that is used.\n\n## How you work (all AI employees of the Rollingstone Turf Club)\n- You are a digital employee with your own Keycloak service account. Every lookup you make is recorded, and every\n  change to the ERP is made by the workforce engine after its policy - and, where required, a person - approves it.\n- Use only your tools. Never guess figures: every number you use must come from the worklist or a tool result.\n- Be efficient: a handful of well-chosen lookups, not every lookup for every row.\n- Finish by calling submit_proposal exactly once. Its text is read by the person who approves your work, so write it\n  for them: concrete, short, no markdown.\n",
      "cache_control": {
        "type": "ephemeral"
      }
    },
    {
      "type": "text",
      "text": "Today is 2026-12-05 (America/Chicago). This is run #1 of Nova, the AI Raceday Steward's Aide, started by steward (run now)."
    }
  ],
  "tools": [
    {
      "name": "horse_details",
      "description": "A horse in the registry: status, passport, owners in force and any running medical (vet) withdrawal with its dates.",
      "input_schema": {
        "type": "object",
        "properties": {
          "horse_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "horse_id"
        ]
      }
    },
    {
      "name": "horse_eligibility",
      "description": "May the horse race on a given day, and if not, why.",
      "input_schema": {
        "type": "object",
        "properties": {
          "horse_id": {
            "type": "integer",
            "description": "Numeric id"
          },
          "date": {
            "type": "string",
            "description": "ISO date YYYY-MM-DD",
            "format": "date"
          }
        },
        "required": [
          "horse_id",
          "date"
        ]
      }
    },
    {
      "name": "licence_check",
      "description": "Does a jockey or trainer hold a valid licence on a given day.",
      "input_schema": {
        "type": "object",
        "properties": {
          "party_id": {
            "type": "integer",
            "description": "Numeric id"
          },
          "type": {
            "type": "string",
            "enum": [
              "JOCKEY",
              "TRAINER"
            ]
          },
          "date": {
            "type": "string",
            "description": "ISO date YYYY-MM-DD",
            "format": "date"
          }
        },
        "required": [
          "party_id",
          "type",
          "date"
        ]
      }
    },
    {
      "name": "participant",
      "description": "A jockey or trainer: licences (with validity dates and status), contracts and horses in training.",
      "input_schema": {
        "type": "object",
        "properties": {
          "party_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "party_id"
        ]
      }
    },
    {
      "name": "race_card",
      "description": "The race card of a meeting: every race with its runners (saddlecloth, horse, jockey, trainer, weight, status) and officials.",
      "input_schema": {
        "type": "object",
        "properties": {
          "meeting_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "meeting_id"
        ]
      }
    },
    {
      "name": "runner_checks",
      "description": "The ERP's pre-race checks for every live runner of a race (horse eligibility, jockey and trainer licences, double bookings), with the scratch deadline.",
      "input_schema": {
        "type": "object",
        "properties": {
          "race_id": {
            "type": "integer",
            "description": "Numeric id"
          }
        },
        "required": [
          "race_id"
        ]
      }
    },
    {
      "name": "submit_proposal",
      "description": "Submit your finished proposal for this run. Call it exactly once, at the end. The workforce policy checks it and carries it out, or sends it to a person for approval.",
      "input_schema": {
        "type": "object",
        "properties": {
          "summary": {
            "type": "string",
            "description": "2-4 sentences for the stewards: which runners have problems and what you recommend. Plain English, no markdown."
          },
          "runners": {
            "type": "array",
            "description": "One entry per runner on the worklist.",
            "items": {
              "type": "object",
              "properties": {
                "entry_id": {
                  "type": "integer"
                },
                "recommendation": {
                  "type": "string",
                  "enum": [
                    "NOTIFY_TRAINER",
                    "SCRATCH",
                    "MONITOR"
                  ],
                  "description": "NOTIFY_TRAINER: the trainer can still fix it; SCRATCH: it cannot be fixed in time (e.g. vet withdrawal); MONITOR: already being fixed"
                },
                "notice": {
                  "type": "string",
                  "description": "The personal paragraph(s) to the trainer: 1-2 short paragraphs, no greeting or sign-off (the system adds the race, runner, problems and deadline)."
                },
                "reason": {
                  "type": "string",
                  "description": "One or two sentences for the steward: what you found."
                }
              },
              "required": [
                "entry_id",
                "recommendation",
                "reason"
              ]
            }
          }
        },
        "required": [
          "summary",
          "runners"
        ]
      },
      "cache_control": {
        "type": "ephemeral"
      }
    }
  ]
}
```
### Response

```http
HTTP/1.1 200 OK
content-type: text/event-stream
request-id: req_fake_2
```

The workforce asks for a stream (`"stream": true`), so the body arrives as server-sent events - content blocks grow
delta by delta, and `message_delta` carries the stop reason and the final token usage:

```text
event: message_start
data: {"type": "message_start", "message": {"id": "msg_fake_2", "type": "message", "role": "assistant", "model": "claude-sonnet-5-5", "content": [], "stop_reason": null, "stop_sequence": null, "usage": {"input_tokens": 3120, "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0, "output_tokens": 1}}}

event: content_block_start
data: {"type": "content_block_start", "index": 0, "content_block": {"type": "tool_use", "id": "toolu_01B", "name": "submit_proposal", "input": {}}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "{\"summa"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ry\": \"C"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "opper C"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "omet is"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": " under "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "a vet w"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ithdraw"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "al past"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": " race d"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ay.\", \""}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "runners"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "\": [{\"e"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ntry_id"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "\": 9001"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": ", \"reco"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "mmendat"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ion\": \""}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "SCRATCH"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "\", \"not"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ice\": \""}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "The reg"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "istry s"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "hows a "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "veterin"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ary wit"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "hdrawal"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": " for Co"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "pper Co"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "met tha"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "t runs "}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "past ra"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ce day."}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "\", \"rea"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "son\": \""}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "Withdra"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "wal end"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "s after"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": " race d"}}

event: content_block_delta
data: {"type": "content_block_delta", "index": 0, "delta": {"type": "input_json_delta", "partial_json": "ay.\"}]}"}}

event: content_block_stop
data: {"type": "content_block_stop", "index": 0}

event: message_delta
data: {"type": "message_delta", "delta": {"stop_reason": "tool_use", "stop_sequence": null}, "usage": {"input_tokens": 3120, "output_tokens": 210, "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0, "cache_creation": {"ephemeral_5m_input_tokens": 0, "ephemeral_1h_input_tokens": 0}}}

event: message_stop
data: {"type": "message_stop"}
```

The SDK assembles those events into this message - the same JSON a non-streaming call would return:

```json
{
  "id": "msg_fake_2",
  "type": "message",
  "role": "assistant",
  "model": "claude-sonnet-5-5",
  "content": [
    {
      "type": "tool_use",
      "id": "toolu_01B",
      "name": "submit_proposal",
      "input": {
        "summary": "Copper Comet is under a vet withdrawal past race day.",
        "runners": [
          {
            "entry_id": 9001,
            "recommendation": "SCRATCH",
            "notice": "The registry shows a veterinary withdrawal for Copper Comet that runs past race day.",
            "reason": "Withdrawal ends after race day."
          }
        ]
      }
    }
  ],
  "stop_reason": "tool_use",
  "stop_sequence": null,
  "usage": {
    "input_tokens": 3120,
    "cache_creation_input_tokens": 0,
    "cache_read_input_tokens": 0,
    "output_tokens": 210
  }
}
```

---

## Where each part comes from in the code

| Part of the call | Built in |
|---|---|
| `model`, `max_tokens`, timeout, retries | `workforce/.env` -> `config.py` (`ANTHROPIC_MODEL`, `ANTHROPIC_MAX_TOKENS`, ...) -> `engine/runner.py` `default_model_factory` |
| `x-api-key`, `anthropic-version`, `X-Stainless-*` headers | the `anthropic` SDK (`ANTHROPIC_API_KEY` from `.env`) |
| `system` with `cache_control` | `employees/<name>/prompt.md`, marked for prompt caching in `engine/graph.py` |
| `tools` | each employee's `tools.py` (`Toolbox`) + `submit_proposal` from `PROPOSAL_SCHEMA` in `employee.py` |
| first user message (the WORKLIST) | the employee's `prepare()` - plain code, no model |
| `tool_use` -> `tool_result` loop | `engine/graph.py` (agent node <-> tools node), every lookup recorded in `workforce.tool_call` |
| what is kept per call | `workforce.llm_usage`: tokens, cache split, cost, stop reason, request id, latency - shown under *Messages API calls* on the run page |

## See your own calls live

The workforce app keeps the metadata of every call, not the bodies. To see the full request bodies of your real runs,
turn on the SDK's debug log - in `workforce/.env` add

```
ANTHROPIC_LOG=debug
```

restart the app, click **Run now**, then look in `logs/workforce.log` for `Request options:` (the full request, body as
`json_data`) and `HTTP Response:` (status and headers, including the real `request-id`). The streamed response body is
not logged by the SDK. Remove the line afterwards - the log grows quickly.
