"""Fixtures. The engine and Flask tests use a throw-away MySQL schema `workforce_test` built from
database/sql/32_workforce.sql (plus LangGraph's checkpoint tables); they are skipped when MySQL is not reachable
(MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PASSWORD). The Messages API is a local fake (tests/fake_anthropic.py) and
the ERP is tests/fakes.py, so no API key, Keycloak or Spring Boot service is needed."""
from __future__ import annotations

import os
import re
from pathlib import Path

import pymysql
import pytest

from workforce.config import Config

ROOT = Path(__file__).resolve().parents[2]
SQL = ROOT / "database" / "sql" / "32_workforce.sql"
CAPTURE_SQL = ROOT / "database" / "sql" / "34_workforce_api_capture.sql"
WIRE_SQL = ROOT / "database" / "sql" / "35_workforce_http_capture.sql"
TEST_DB = "workforce_test"

ROLES = {
    "buyer": ["PROCUREMENT_MANAGE", "PROCUREMENT_VIEW", "INVENTORY_VIEW", "CORE_VIEW"],
    "accountant": ["GL_MANAGE", "AP_MANAGE", "AR_MANAGE", "AR_VIEW", "TREASURY_MANAGE", "CORE_VIEW"],
    "storekeeper": ["INVENTORY_MANAGE", "INVENTORY_VIEW", "PROCUREMENT_VIEW", "CORE_VIEW"],
    "auditor": ["TC_AUDITOR", "AR_VIEW", "PROCUREMENT_VIEW", "INVENTORY_VIEW", "CORE_VIEW"],
    "tcadmin": ["TC_ADMIN", "PROCUREMENT_MANAGE", "AR_MANAGE", "CORE_MANAGE", "INVENTORY_MANAGE"],
    "steward": ["RACING_MANAGE", "RACING_VIEW", "CORE_VIEW"],
    "tote": ["WAGERING_MANAGE", "WAGERING_VIEW", "CORE_VIEW"],
    "registrar": ["HORSE_MANAGE", "PARTICIPANT_MANAGE", "PARTICIPANT_VIEW", "CORE_VIEW"],
    "memberdesk": ["MEMBERSHIP_MANAGE", "MEMBERSHIP_VIEW", "CORE_VIEW"],
    "hospitality": ["HOSPITALITY_MANAGE", "HOSPITALITY_VIEW", "CORE_VIEW"],
}


def statements(sql: str) -> list[str]:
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
    cfg.SYNC_RUNS = True
    cfg.SCHEDULER = "off"
    cfg.MAIL_MODE = "log"
    cfg.CLUB_TIMEZONE = "America/Chicago"
    return cfg


@pytest.fixture(scope="session")
def mysql_schema(test_config):
    try:
        conn = pymysql.connect(host=test_config.MYSQL_HOST, port=test_config.MYSQL_PORT, user=test_config.MYSQL_USER,
                               password=test_config.MYSQL_PASSWORD, autocommit=True, connect_timeout=3)
    except pymysql.err.OperationalError as e:
        pytest.skip(f"MySQL not reachable: {e}")
    sql = (SQL.read_text() + "\n" + CAPTURE_SQL.read_text() + "\n" + WIRE_SQL.read_text()).replace("`workforce`", f"`{TEST_DB}`").replace(
        "'workforce'", f"'{TEST_DB}'")
    with conn.cursor() as cur:
        cur.execute(f"DROP DATABASE IF EXISTS `{TEST_DB}`")
        for stmt in statements(sql):
            if "enterprise_core" in stmt:      # the AI parties belong to the real ERP schema, not the test schema
                continue
            cur.execute(stmt)
    yield TEST_DB
    with conn.cursor() as cur:
        if not os.environ.get("KEEP_TEST_DB"):
            cur.execute(f"DROP DATABASE IF EXISTS `{TEST_DB}`")
    conn.close()


@pytest.fixture()
def clean_db(test_config, mysql_schema):
    """Empties the workforce tables between tests (the guard triggers forbid DELETE, TRUNCATE bypasses them)."""
    conn = pymysql.connect(host=test_config.MYSQL_HOST, port=test_config.MYSQL_PORT, user=test_config.MYSQL_USER,
                           password=test_config.MYSQL_PASSWORD, database=TEST_DB, autocommit=True)
    with conn.cursor() as cur:
        cur.execute("SET FOREIGN_KEY_CHECKS = 0")
        cur.execute("SELECT table_name FROM information_schema.tables WHERE table_schema = %s AND table_type = 'BASE TABLE'",
                    (TEST_DB,))
        for (name,) in cur.fetchall():
            if name != "checkpoint_migrations":   # LangGraph's schema version - keep it so setup() stays a no-op
                cur.execute(f"TRUNCATE TABLE `{TEST_DB}`.`{name}`")
        cur.execute("SET FOREIGN_KEY_CHECKS = 1")
    conn.close()
    yield


@pytest.fixture()
def fake_llm():
    from .fake_anthropic import FakeAnthropic
    with FakeAnthropic() as fake:
        yield fake


@pytest.fixture()
def erp():
    from .fakes import FakeErp
    return FakeErp()


@pytest.fixture()
def model_factory(fake_llm):
    from langchain_anthropic import ChatAnthropic

    def factory(cfg):
        return ChatAnthropic(model=cfg.ANTHROPIC_MODEL, api_key=cfg.ANTHROPIC_API_KEY, base_url=fake_llm.url,
                             max_tokens=1024, max_retries=0, stream_usage=True)
    return factory


@pytest.fixture()
def engine(test_config, clean_db, erp, model_factory):
    from workforce.db import Database
    from workforce.employees import load_roster
    from workforce.engine.runner import Engine
    from workforce.platform import Platform

    eng = Engine(test_config, Database(test_config), Platform(test_config, api_factory=erp.client), load_roster(),
                 model_factory=model_factory)
    eng.setup()
    yield eng
    eng.shutdown()


@pytest.fixture()
def app(test_config, clean_db, erp, model_factory):
    from workforce import create_app
    from workforce.platform import Platform

    app = create_app(test_config, TESTING=True, START_SCHEDULER=False, platform=Platform(test_config, api_factory=erp.client),
                     model_factory=model_factory)
    yield app
    app.extensions["workforce.engine"].shutdown()


def login(client, username: str):
    with client.session_transaction() as s:
        s["user"] = {"username": username, "name": username.title(), "email": f"{username}@rstc.example",
                     "roles": ROLES[username]}
        s["id_token"] = "x"
