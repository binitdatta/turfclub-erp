"""Venue time (America/Chicago) <-> UTC, and the history window."""
from datetime import date, datetime, time, timedelta, timezone
from zoneinfo import ZoneInfo

VENUE_TZ = ZoneInfo("America/Chicago")


def to_utc(local_dt):
    """Naive venue-local datetime -> naive UTC datetime."""
    return local_dt.replace(tzinfo=VENUE_TZ).astimezone(timezone.utc).replace(tzinfo=None)


def at(day, hh, mm=0, ss=0):
    return datetime.combine(day, time(hh, mm, ss))


def days(start, end):
    """start .. end inclusive."""
    d = start
    while d <= end:
        yield d
        d += timedelta(days=1)


def month_end(d):
    nxt = (d.replace(day=28) + timedelta(days=4)).replace(day=1)
    return nxt - timedelta(days=1)


def add_months(d, n):
    m = d.month - 1 + n
    y = d.year + m // 12
    m = m % 12 + 1
    last = month_end(date(y, m, 1)).day
    return date(y, m, min(d.day, last))


class Window:
    """The 12 months of history: start = today - 364 days, end = yesterday (venue dates)."""

    def __init__(self, today):
        self.today = today
        self.end = today - timedelta(days=1)
        self.start = today - timedelta(days=364)

    def contains(self, d):
        return self.start <= d <= self.end
