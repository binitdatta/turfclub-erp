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


def _bool(name: str, default: bool) -> bool:
    return (_env(name, "true" if default else "false") or "").lower() in ("1", "true", "yes", "on")


# Module code -> (default base URL, display name). Same registry as turfclub-defaults.properties and TurfBot.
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
    SECRET_KEY: str = field(default_factory=lambda: _env("FLASK_SECRET_KEY", "change-me-workforce-dev-secret"))
    PORT: int = field(default_factory=lambda: _int("WORKFORCE_PORT", 8121))
    BASE_URL: str = field(default_factory=lambda: _env("WORKFORCE_BASE_URL", "http://localhost:8121"))
    SESSION_COOKIE_NAME: str = "TC_WORKFORCE_SID"
    SESSION_HOURS: int = field(default_factory=lambda: _int("SESSION_HOURS", 8))
    CLUB_TIMEZONE: str = field(default_factory=lambda: _env("CLUB_TIMEZONE", "America/Chicago"))
    ERP_PORTAL_URL: str = field(default_factory=lambda: _env("ERP_PORTAL_URL", "http://localhost:8101"))

    # Keycloak: people sign in with the shared public PKCE client; each AI employee has its own confidential client
    KEYCLOAK_ISSUER: str = field(default_factory=lambda: _env("KEYCLOAK_ISSUER", "http://localhost:8080/realms/turfclub"))
    KEYCLOAK_CLIENT_ID: str = field(default_factory=lambda: _env("KEYCLOAK_CLIENT_ID", "turfclub-web"))
    HTTP_TIMEOUT: int = field(default_factory=lambda: _int("HTTP_TIMEOUT_SECONDS", 15))

    # MySQL (schema workforce: roster, runs, approvals, actions, documents, usage + LangGraph checkpoints)
    MYSQL_HOST: str = field(default_factory=lambda: _env("MYSQL_HOST", "localhost"))
    MYSQL_PORT: int = field(default_factory=lambda: _int("MYSQL_PORT", 3306))
    MYSQL_USER: str = field(default_factory=lambda: _env("MYSQL_USER", "root"))
    MYSQL_PASSWORD: str = field(default_factory=lambda: _env("MYSQL_PASSWORD", "localroot"))
    MYSQL_DATABASE: str = field(default_factory=lambda: _env("MYSQL_DATABASE", "workforce"))

    # Anthropic Messages API
    ANTHROPIC_API_KEY: str | None = field(default_factory=lambda: _env("ANTHROPIC_API_KEY"))
    ANTHROPIC_BASE_URL: str | None = field(default_factory=lambda: _env("ANTHROPIC_BASE_URL"))
    ANTHROPIC_MODEL: str = field(default_factory=lambda: _env("ANTHROPIC_MODEL", "claude-sonnet-5-5"))
    ANTHROPIC_MAX_TOKENS: int = field(default_factory=lambda: _int("ANTHROPIC_MAX_TOKENS", 4096))
    ANTHROPIC_TEMPERATURE: float | None = field(
        default_factory=lambda: float(_env("ANTHROPIC_TEMPERATURE")) if _env("ANTHROPIC_TEMPERATURE") else None)
    ANTHROPIC_TIMEOUT: int = field(default_factory=lambda: _int("ANTHROPIC_TIMEOUT_SECONDS", 120))
    ANTHROPIC_MAX_RETRIES: int = field(default_factory=lambda: _int("ANTHROPIC_MAX_RETRIES", 2))
    ANTHROPIC_PROMPT_CACHE: bool = field(default_factory=lambda: _bool("ANTHROPIC_PROMPT_CACHE", True))
    PRICE_INPUT_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_INPUT_PER_MTOK", "3.00"))
    PRICE_OUTPUT_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_OUTPUT_PER_MTOK", "15.00"))
    PRICE_CACHE_WRITE_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_CACHE_WRITE_PER_MTOK", "3.75"))
    PRICE_CACHE_READ_PER_MTOK: Decimal = field(default_factory=lambda: _dec("PRICE_CACHE_READ_PER_MTOK", "0.30"))

    # engine
    MAX_TOOL_ROUNDS: int = field(default_factory=lambda: _int("MAX_TOOL_ROUNDS", 10))
    TOOL_RESULT_MAX_CHARS: int = field(default_factory=lambda: _int("TOOL_RESULT_MAX_CHARS", 12000))
    TOOL_RESULT_MAX_ROWS: int = field(default_factory=lambda: _int("TOOL_RESULT_MAX_ROWS", 100))
    STORED_RESULT_MAX_CHARS: int = field(default_factory=lambda: _int("STORED_RESULT_MAX_CHARS", 2_000_000))
    # training: keep every Claude Messages API call exactly as it travelled (workforce.api_exchange, the API calls pages)
    CAPTURE_API: bool = field(default_factory=lambda: _bool("WORKFORCE_CAPTURE_API", True))
    CAPTURE_MAX_BYTES: int = field(default_factory=lambda: _int("WORKFORCE_CAPTURE_MAX_BYTES", 5_000_000))
    CAPTURE_ERP: bool = field(default_factory=lambda: _bool("WORKFORCE_CAPTURE_ERP", True))
    RUN_THREADS: int = field(default_factory=lambda: _int("WORKFORCE_RUN_THREADS", 4))
    # embedded: the web process also runs the 24/7 scheduler; off: run `python -m workforce.worker` separately.
    # Either way only ONE process schedules at a time (a MySQL named lock elects the leader).
    SCHEDULER: str = field(default_factory=lambda: (_env("WORKFORCE_SCHEDULER", "embedded") or "embedded").lower())
    ESCALATION_CHECK_MINUTES: int = field(default_factory=lambda: _int("ESCALATION_CHECK_MINUTES", 5))
    # tests: run the graph in the request thread instead of the background pool
    SYNC_RUNS: bool = field(default_factory=lambda: _bool("WORKFORCE_SYNC_RUNS", False))
    # log: letters are stored and written to the log; smtp: also e-mailed through SMTP_HOST
    MAIL_MODE: str = field(default_factory=lambda: (_env("MAIL_MODE", "log") or "log").lower())
    SMTP_HOST: str | None = field(default_factory=lambda: _env("SMTP_HOST"))
    SMTP_PORT: int = field(default_factory=lambda: _int("SMTP_PORT", 587))
    SMTP_USER: str | None = field(default_factory=lambda: _env("SMTP_USER"))
    SMTP_PASSWORD: str | None = field(default_factory=lambda: _env("SMTP_PASSWORD"))
    SMTP_STARTTLS: bool = field(default_factory=lambda: _bool("SMTP_STARTTLS", True))
    MAIL_FROM: str = field(default_factory=lambda: _env("MAIL_FROM", "accounts@rstc.example"))

    def module_url(self, code: str) -> str:
        default, _ = MODULES[code]
        return _env(f"{code}_URL", default).rstrip("/")

    def module_name(self, code: str) -> str:
        return MODULES[code][1]

    def employee(self, code: str, key: str, default: str | None = None) -> str | None:
        """Per-employee setting: REPLENISHER_AUTO_LIMIT, COLLECTIONS_CRON, ..."""
        return _env(f"{code.upper()}_{key}", default)

    def employee_int(self, code: str, key: str, default: int) -> int:
        return int(self.employee(code, key, str(default)))

    def employee_dec(self, code: str, key: str, default: str) -> Decimal:
        return Decimal(self.employee(code, key, default))

    def employee_bool(self, code: str, key: str, default: bool) -> bool:
        return (self.employee(code, key, "true" if default else "false") or "").lower() in ("1", "true", "yes", "on")

    @property
    def mysql_url(self) -> str:
        from urllib.parse import quote
        return (f"mysql://{quote(self.MYSQL_USER, safe='')}:{quote(self.MYSQL_PASSWORD, safe='')}@{self.MYSQL_HOST}:"
                f"{self.MYSQL_PORT}/{self.MYSQL_DATABASE}")
