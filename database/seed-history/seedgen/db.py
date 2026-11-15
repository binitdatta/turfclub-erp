"""Database access for the seed-history generator.

Every business action runs "as" a user at a moment in the past:
  SET TIMESTAMP   -> CURRENT_TIMESTAMP(6) (created_at, updated_at, audit_event, outbox next_attempt_at) is historic
  @app_actor      -> the audit and version triggers record the realistic user (registrar, steward, tote ...)
  @request_id     -> one id per action, as the services set it per HTTP request
The guard triggers stay on: an invalid history fails loudly instead of being written.
"""
import os
import uuid
from datetime import date, datetime, timezone
from decimal import Decimal

import pymysql

from .clock import to_utc

ENTITY = 1
CURRENCY = "USD"


class Db:
    def __init__(self, host=None, port=None, user=None, password=None):
        self.conn = pymysql.connect(
            host=host or os.environ.get("MYSQL_HOST", "localhost"),
            port=int(port or os.environ.get("MYSQL_PORT", "3306")),
            user=user or os.environ.get("MYSQL_USER", "root"),
            password=password if password is not None else os.environ.get("MYSQL_PWD", "localroot"),
            charset="utf8mb4", autocommit=False)
        self.cur = self.conn.cursor()
        self.cur.execute("SET time_zone = '+00:00'")
        self.actor = "seed-history"
        self.now_utc = None
        self.request_seq = 0
        self.outbox_count = 0
        # event uuids continue after the rows already there, so later phases never collide with earlier ones
        self.uuid_base = int(self.one("SELECT COALESCE(MAX(id), 0) FROM integration.accounting_event_outbox"))

    # ------------------------------------------------------------------ session clock / actor
    def at(self, local_dt, actor):
        """Acts as `actor` at venue-local time `local_dt` (America/Chicago)."""
        return self.at_utc(to_utc(local_dt), actor)

    def at_utc(self, utc_dt, actor):
        self.now_utc = utc_dt
        self.actor = actor
        self.request_seq += 1
        epoch = utc_dt.replace(tzinfo=timezone.utc).timestamp()
        rid = "seed-%08d" % self.request_seq
        self.cur.execute("SET TIMESTAMP = %s, @app_actor = %s, @request_id = %s", (epoch, actor, rid))
        return self

    def real_time(self):
        self.cur.execute("SET TIMESTAMP = DEFAULT, @app_actor = %s, @request_id = NULL", (self.actor,))

    # ------------------------------------------------------------------ plain SQL
    def q(self, sql, args=None):
        self.cur.execute(sql, args)
        return self.cur.fetchall()

    def one(self, sql, args=None):
        self.cur.execute(sql, args)
        row = self.cur.fetchone()
        return None if row is None else (row[0] if len(row) == 1 else row)

    def x(self, sql, args=None):
        return self.cur.execute(sql, args)

    def commit(self):
        self.conn.commit()

    def rollback(self):
        self.conn.rollback()

    # ------------------------------------------------------------------ row helpers
    def ins(self, table, row, audit=True):
        """INSERT a row; created_by / updated_by default to the acting user. Returns the new id."""
        row = dict(row)
        if audit:
            row.setdefault("created_by", self.actor)
            row.setdefault("updated_by", self.actor)
        cols = ", ".join("`%s`" % c for c in row)
        marks = ", ".join(["%s"] * len(row))
        self.cur.execute("INSERT INTO %s (%s) VALUES (%s)" % (table, cols, marks), [_val(v) for v in row.values()])
        return self.cur.lastrowid

    def upd(self, table, row_id, changes):
        """UPDATE by id; the version trigger bumps version_no and stamps updated_by from @app_actor."""
        changes = dict(changes)
        changes["updated_by"] = self.actor
        sets = ", ".join("`%s` = %%s" % c for c in changes)
        self.cur.execute("UPDATE %s SET %s WHERE id = %%s" % (table, sets), [_val(v) for v in changes.values()] + [row_id])

    # ------------------------------------------------------------------ DocumentNumberService
    def next_doc(self, prefix, doc_date, entity=ENTITY):
        code = "%s-%d" % (prefix, doc_date.year)
        self.cur.execute("INSERT INTO integration.document_sequence (entity_id, sequence_code, next_value, created_by, updated_by) "
                         "VALUES (%s, %s, 1, %s, %s) ON DUPLICATE KEY UPDATE sequence_code = sequence_code",
                         (entity, code, self.actor, self.actor))
        value = self.one("SELECT next_value FROM integration.document_sequence WHERE entity_id = %s AND sequence_code = %s FOR UPDATE",
                         (entity, code))
        self.cur.execute("UPDATE integration.document_sequence SET next_value = next_value + 1, updated_by = %s "
                         "WHERE entity_id = %s AND sequence_code = %s", (self.actor, entity, code))
        return "%s-%06d" % (code, value)

    # ------------------------------------------------------------------ AccountingEventPublisher
    def publish(self, module, code, ref, event_date, amount, party=None, text=None, debit=None, credit=None,
                currency=CURRENCY, entity=ENTITY):
        """A PENDING outbox row exactly as the service writes it; the module's OutboxRelay delivers it to the GL."""
        amount = Decimal(amount).quantize(Decimal("0.01"))
        if amount <= 0:
            return None
        if text and len(text) > 255:
            text = text[:255]
        self.cur.execute(
            "INSERT INTO integration.accounting_event_outbox (event_uuid, entity_id, source_module, event_code, source_reference, "
            "event_date, currency, amount, party_id, description, debit_account_code, credit_account_code, status, created_by, updated_by) "
            "VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, 'PENDING', %s, %s)",
            (str(uuid.UUID(int=_rng_uuid(self))), entity, module, code, ref, event_date, currency, amount, party, text,
             debit, credit, self.actor, self.actor))
        self.outbox_count += 1
        return self.cur.lastrowid


def _val(v):
    if isinstance(v, bool):
        return 1 if v else 0
    return v


def _rng_uuid(db):
    # deterministic, unique event uuids (version-4 layout) so two runs on fresh installs are identical
    n = db.uuid_base + db.outbox_count + 1
    base = 0x5EED0000_0000_4000_8000_000000000000
    return base + n


def as_date(d):
    return d.date() if isinstance(d, datetime) else d


__all__ = ["Db", "ENTITY", "CURRENCY", "as_date", "date"]
