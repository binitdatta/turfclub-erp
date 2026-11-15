"""Fixtures. The Flask tests use a throw-away MySQL schema `chatbot_test` built from database/sql/31_stage9.sql;
they are skipped when MySQL is not reachable (MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PASSWORD)."""
from __future__ import annotations

import os
import re
from datetime import datetime
from pathlib import Path
from zoneinfo import ZoneInfo

import pymysql
import pytest

from turfbot.config import Config

ROOT = Path(__file__).resolve().parents[2]
SQL = ROOT / "database" / "sql" / "31_stage9.sql"
TEST_DB = "chatbot_test"

ROLES = {
    "accountant": ["GL_MANAGE", "GL_VIEW", "AP_MANAGE", "AP_VIEW", "AR_MANAGE", "AR_VIEW", "TREASURY_MANAGE", "TREASURY_VIEW", "CORE_VIEW"],
    "steward": ["RACING_MANAGE", "RACING_VIEW", "HORSE_VIEW", "PARTICIPANT_VIEW", "CORE_VIEW"],
    "auditor": ["TC_AUDITOR", "CORE_VIEW", "GL_VIEW", "AP_VIEW", "AR_VIEW", "RACING_VIEW", "INVENTORY_VIEW"],
    "storekeeper": ["INVENTORY_MANAGE", "INVENTORY_VIEW", "PROCUREMENT_VIEW", "CORE_VIEW"],
}


def _statements(sql: str) -> list[str]:
    out, delim, buf = [], ";", []
    for line in sql.splitlines():
        m = re.match(r"^\s*DELIMITER\s+(\S+)\s*$", line)
        if m:
            delim = m.group(1)
            continue
        buf.append(line)
        joined = "\n".join(buf).strip()
        if joined.endswith(delim):
            stmt = joined[: -len(delim)].strip()
            if stmt and not all(l.strip().startswith("--") or not l.strip() for l in stmt.splitlines()):
                out.append(stmt)
            buf = []
    return out


@pytest.fixture(scope="session")
def test_config() -> Config:
    cfg = Config()
    cfg.MYSQL_DATABASE = TEST_DB
    cfg.ANTHROPIC_API_KEY = "sk-ant-test"
    cfg.ANTHROPIC_MODEL = "claude-test-model"
    cfg.SECRET_KEY = "test-secret"
    return cfg


@pytest.fixture(scope="session")
def mysql_schema(test_config):
    try:
        conn = pymysql.connect(host=test_config.MYSQL_HOST, port=test_config.MYSQL_PORT, user=test_config.MYSQL_USER,
                               password=test_config.MYSQL_PASSWORD, autocommit=True, connect_timeout=3)
    except pymysql.err.OperationalError as e:
        pytest.skip(f"MySQL not reachable: {e}")
    sql = SQL.read_text().replace("`chatbot`", f"`{TEST_DB}`").replace("'chatbot'", f"'{TEST_DB}'")
    with conn.cursor() as cur:
        cur.execute(f"DROP DATABASE IF EXISTS `{TEST_DB}`")
        for stmt in _statements(sql):
            cur.execute(stmt)
    yield TEST_DB
    with conn.cursor() as cur:
        if not os.environ.get("KEEP_TEST_DB"):
            cur.execute(f"DROP DATABASE IF EXISTS `{TEST_DB}`")
    conn.close()


@pytest.fixture()
def fake_llm():
    from .fake_anthropic import FakeAnthropic
    with FakeAnthropic() as fake:
        yield fake


@pytest.fixture()
def fake_api():
    from .fakes import FakeApi
    return FakeApi()


@pytest.fixture()
def app(test_config, mysql_schema, fake_llm, fake_api):
    from langchain_anthropic import ChatAnthropic

    from turfbot import create_app

    def factory(cfg):
        return ChatAnthropic(model=cfg.ANTHROPIC_MODEL, api_key=cfg.ANTHROPIC_API_KEY, base_url=fake_llm.url,
                             max_tokens=512, max_retries=0, stream_usage=True)

    app = create_app(test_config, TESTING=True, api_client=fake_api, agent_model_factory=factory,
                     clock=lambda: datetime(2026, 10, 24, 10, 30, tzinfo=ZoneInfo("America/Chicago")))
    return app


def login(client, username: str):
    with client.session_transaction() as s:
        s["user"] = {"username": username, "name": username.title(), "email": f"{username}@turfclub.example",
                     "roles": ROLES[username]}
        s["id_token"] = "x"
