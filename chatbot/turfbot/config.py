"""Configuration from environment variables (a .env file next to run.py is loaded first)."""
from __future__ import annotations

import os
from dataclasses import dataclass, field
from decimal import Decimal


def _env(name: str, default: str | None = None) -> str | None:
    value = os.environ.get(name)
    return value if value not in (None, "") else default


def _int(name: str, default: int) -> int:
    return int(_env(name, str(default)))


def _dec(name: str, default: str) -> Decimal:
    return Decimal(_env(name, default))


# Module code -> (default base URL, display name). Same registry as turfclub-defaults.properties.
MODULES: dict[str, tuple[str, str]] = {
    "CORE": ("http://localhost:8101", "Enterprise Core"),
    "GL": ("http://localhost:8102", "General Ledger"),
    "HORSE": ("http://localhost:8103", "Horse Registry"),
    "PARTICIPANT": ("http://localhost:8104", "Jockeys, Owners & Trainers"),
    "RACING": ("http://localhost:8105", "Race Operations"),
    "WAGERING": ("http://localhost:8106", "Wagering"),
    "PRIZE": ("http://localhost:8107", "Prize Distribution"),
    "MEMBERSHIP": ("http://localhost:8108", "Club Membership"),
    "HOSPITALITY": ("http://localhost:8109", "Restaurants & Events"),
    "INVENTORY": ("http://localhost:8110", "Inventory Control"),
    "PROCUREMENT": ("http://localhost:8111", "Purchasing"),
    "AP": ("http://localhost:8112", "Accounts Payable"),
    "AR": ("http://localhost:8113", "Accounts Receivable"),
    "TREASURY": ("http://localhost:8114", "Treasury"),
}


@dataclass
class Config:
    # web
    SECRET_KEY: str = field(default_factory=lambda: _env("FLASK_SECRET_KEY", "change-me-turfbot-dev-secret"))
    PORT: int = field(default_factory=lambda: _int("CHATBOT_PORT", 8120))
    BASE_URL: str = field(default_factory=lambda: _env("CHATBOT_BASE_URL", "http://localhost:8120"))
    SESSION_COOKIE_NAME: str = "TC_CHATBOT_SID"
    SESSION_HOURS: int = field(default_factory=lambda: _int("SESSION_HOURS", 8))
    CLUB_TIMEZONE: str = field(default_factory=lambda: _env("CLUB_TIMEZONE", "America/Chicago"))

    # Keycloak: users sign in with the shared public PKCE client; tools call the APIs as svc-chatbot
    KEYCLOAK_ISSUER: str = field(default_factory=lambda: _env("KEYCLOAK_ISSUER", "http://localhost:8080/realms/turfclub"))
    KEYCLOAK_CLIENT_ID: str = field(default_factory=lambda: _env("KEYCLOAK_CLIENT_ID", "turfclub-web"))
    SVC_CLIENT_ID: str = field(default_factory=lambda: _env("SVC_CLIENT_ID", "svc-chatbot"))
    SVC_CLIENT_SECRET: str = field(default_factory=lambda: _env("SVC_CLIENT_SECRET", "svc-chatbot-secret"))
    HTTP_TIMEOUT: int = field(default_factory=lambda: _int("HTTP_TIMEOUT_SECONDS", 15))

    # MySQL (schema chatbot: conversations, messages, tool calls, LLM usage)
    MYSQL_HOST: str = field(default_factory=lambda: _env("MYSQL_HOST", "localhost"))
    MYSQL_PORT: int = field(default_factory=lambda: _int("MYSQL_PORT", 3306))
    MYSQL_USER: str = field(default_factory=lambda: _env("MYSQL_USER", "root"))
    MYSQL_PASSWORD: str = field(default_factory=lambda: _env("MYSQL_PASSWORD", "localroot"))
    MYSQL_DATABASE: str = field(default_factory=lambda: _env("MYSQL_DATABASE", "chatbot"))

    # Anthropic Messages API
    ANTHROPIC_API_KEY: str | None = field(default_factory=lambda: _env("ANTHROPIC_API_KEY"))
    # optional: an API gateway / proxy in front of api.anthropic.com
    ANTHROPIC_BASE_URL: str | None = field(default_factory=lambda: _env("ANTHROPIC_BASE_URL"))
    ANTHROPIC_MODEL: str = field(default_factory=lambda: _env("ANTHROPIC_MODEL", "claude-sonnet-5-5"))
    ANTHROPIC_MAX_TOKENS: int = field(default_factory=lambda: _int("ANTHROPIC_MAX_TOKENS", 2048))
    # leave unset to use the model's default sampling (some newer models accept only their default)
    ANTHROPIC_TEMPERATURE: float | None = field(
        default_factory=lambda: float(_env("ANTHROPIC_TEMPERATURE")) if _env("ANTHROPIC_TEMPERATURE") else None)
    ANTHROPIC_TIMEOUT: int = field(default_factory=lambda: _int("ANTHROPIC_TIMEOUT_SECONDS", 60))
    ANTHROPIC_MAX_RETRIES: int = field(default_factory=lambda: _int("ANTHROPIC_MAX_RETRIES", 2))
    # prompt caching of the system prompt and tool definitions (cheaper, faster repeat turns)
    ANTHROPIC_PROMPT_CACHE: bool = field(default_factory=lambda: _env("ANTHROPIC_PROMPT_CACHE", "true").lower() == "true")
    # USD per million tokens, for the usage dashboard - set them to your model's price list
    PRICE_INPUT_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_INPUT_PER_MTOK", "3.00"))
    PRICE_OUTPUT_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_OUTPUT_PER_MTOK", "15.00"))
    PRICE_CACHE_WRITE_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_CACHE_WRITE_PER_MTOK", "3.75"))
    PRICE_CACHE_READ_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_CACHE_READ_PER_MTOK", "0.30"))

    # agent
    MAX_TOOL_ROUNDS: int = field(default_factory=lambda: _int("MAX_TOOL_ROUNDS", 8))
    HISTORY_TURNS: int = field(default_factory=lambda: _int("HISTORY_TURNS", 10))
    TOOL_RESULT_MAX_CHARS: int = field(default_factory=lambda: _int("TOOL_RESULT_MAX_CHARS", 12000))
    TOOL_RESULT_MAX_ROWS: int = field(default_factory=lambda: _int("TOOL_RESULT_MAX_ROWS", 100))
    QUESTION_MAX_CHARS: int = field(default_factory=lambda: _int("QUESTION_MAX_CHARS", 4000))
    # the full tool result kept for the Excel export (the model only sees the truncated copy)
    STORED_RESULT_MAX_CHARS: int = field(default_factory=lambda: _int("STORED_RESULT_MAX_CHARS", 4_000_000))

    def module_url(self, code: str) -> str:
        default, _ = MODULES[code]
        return _env(f"{code}_URL", default).rstrip("/")

    def module_name(self, code: str) -> str:
        return MODULES[code][1]
