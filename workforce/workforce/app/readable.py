"""A readable rendering of JSON for people (the API call pages): no backslash escapes, no line longer than WIDTH.

Strings that hold line breaks, double quotes, backslashes or more text than fits on the line are shown as text blocks
between triple quotes, wrapped at WIDTH; text that is itself JSON (a worklist, a tool result) is expanded into indented
JSON inside the block. Every value is kept in full - only escaping and line breaking change."""
from __future__ import annotations

import json
import re
import textwrap

WIDTH = 100
STEP = "  "


def _inline_ok(s: str) -> bool:
    """A string that can stay on one line: no line break or backslash, and not long."""
    return "\n" not in s and "\\" not in s and len(s) <= 60 and ('"' not in s or "`" not in s)


def _scalar(v) -> str:
    if isinstance(v, str):
        return ("`" + v + "`") if '"' in v else ('"' + v + '"')
    return json.dumps(v, ensure_ascii=False)


def _needs_block(s: str, room: int) -> bool:
    return "\n" in s or '"' in s or "\\" in s or len(s) + 2 > room


def _parse_json(text: str):
    t = text.strip()
    if t[:1] in "{[":
        try:
            return True, json.loads(t)
        except ValueError:
            return False, None
    return False, None


def _reflow(lines: list[str]) -> list[str]:
    """Joins hard-wrapped lines: a line continues the previous one unless it is blank, a heading, a list item, JSON,
    or the previous line was blank / a heading."""
    out: list[str] = []
    for line in lines:
        starts = (not line.strip() or line.lstrip().startswith(("#", "{", "[", "|")) or
                  re.match(r"^\s*(?:[-*]|\d+\.)\s+", line) is not None)
        if out and not starts and out[-1].strip() and not out[-1].lstrip().startswith(("#", "{", "[", "|")):
            out[-1] = out[-1].rstrip() + " " + line.strip()
        else:
            out.append(line)
    return out


def _text_lines(s: str, indent: str) -> list[str]:
    """The lines of a text block: JSON lines expanded, prose wrapped."""
    room = max(40, WIDTH - len(indent))
    ok, parsed = _parse_json(s)
    if ok:
        return render(parsed, indent)
    out: list[str] = []
    for line in _reflow(s.split("\n")):
        ok, parsed = _parse_json(line)
        if ok and line.strip():
            out.extend(render(parsed, indent))
            continue
        if not line.strip():
            out.append("")
            continue
        lead = len(line) - len(line.lstrip(" "))
        bullet = ""
        body = line.strip()
        for b in ("- ", "* ", "1. ", "2. ", "3. ", "4. ", "5. "):
            if body.startswith(b):
                bullet = b
                break
        first = indent + " " * lead
        rest = indent + " " * (lead + len(bullet))
        out.extend(textwrap.wrap(body, width=room + len(indent), initial_indent=first, subsequent_indent=rest,
                                 break_long_words=True, break_on_hyphens=False) or [first])
    return out


def _string(s: str, indent: str, prefix: str, suffix: str) -> list[str]:
    room = WIDTH - len(indent) - len(prefix) - len(suffix)
    if not _needs_block(s, room):
        return [indent + prefix + _scalar(s) + suffix]
    if _inline_ok(s) and len(s) + 2 <= room:
        return [indent + prefix + _scalar(s) + suffix]                  # a short fragment such as {"summa
    return [indent + prefix + '"""'] + _text_lines(s, indent + STEP) + [indent + '"""' + suffix]


def render(v, indent: str = "", prefix: str = "", suffix: str = "") -> list[str]:
    if isinstance(v, str):
        return _string(v, indent, prefix, suffix)
    if isinstance(v, dict):
        if not v:
            return [indent + prefix + "{}" + suffix]
        one = _one_line(v)
        if one is not None and len(indent) + len(prefix) + len(one) + len(suffix) <= WIDTH:
            return [indent + prefix + one + suffix]
        lines = [indent + prefix + "{"]
        items = list(v.items())
        for i, (k, val) in enumerate(items):
            lines.extend(render(val, indent + STEP, '"' + k + '": ', "," if i < len(items) - 1 else ""))
        lines.append(indent + "}" + suffix)
        return lines
    if isinstance(v, list):
        if not v:
            return [indent + prefix + "[]" + suffix]
        one = _one_line(v)
        if one is not None and len(indent) + len(prefix) + len(one) + len(suffix) <= WIDTH:
            return [indent + prefix + one + suffix]
        lines = [indent + prefix + "["]
        for i, val in enumerate(v):
            lines.extend(render(val, indent + STEP, "", "," if i < len(v) - 1 else ""))
        lines.append(indent + "]" + suffix)
        return lines
    return [indent + prefix + _scalar(v) + suffix]


def _one_line(v) -> str | None:
    """Compact form when it holds no string that would need a block."""
    def ok(x):
        if isinstance(x, str):
            return _inline_ok(x)
        if isinstance(x, dict):
            return all(ok(y) for y in x.values())
        if isinstance(x, list):
            return all(ok(y) for y in x)
        return True
    if not ok(v):
        return None

    def one(x):
        if isinstance(x, dict):
            return "{" + ", ".join('"' + k + '": ' + one(y) for k, y in x.items()) + "}"
        if isinstance(x, list):
            return "[" + ", ".join(one(y) for y in x) + "]"
        return _scalar(x)
    return one(v)


def block(v) -> str:
    return "\n".join(render(v))
