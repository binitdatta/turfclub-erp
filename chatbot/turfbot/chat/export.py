"""Excel export of a tool result (the full rows the answer was built from), via openpyxl."""
from __future__ import annotations

import io
import json
from datetime import datetime
from typing import Any

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter

HEADER_FILL = PatternFill("solid", fgColor="3B5BFD")
TITLE_FONT = Font(bold=True, size=13, color="0B1F4B")


def _flatten(row: Any, prefix: str = "") -> dict[str, Any]:
    out: dict[str, Any] = {}
    if not isinstance(row, dict):
        return {prefix or "value": row}
    for k, v in row.items():
        key = f"{prefix}{k}"
        if isinstance(v, dict):
            out.update(_flatten(v, key + "."))
        elif isinstance(v, list):
            if v and all(not isinstance(x, (dict, list)) for x in v):
                out[key] = ", ".join(str(x) for x in v)
            else:
                out[key] = f"{len(v)} item(s)" if v else ""
        else:
            out[key] = v
    return out


def tables(result: Any, name: str = "Result") -> list[tuple[str, list[dict[str, Any]]]]:
    """Every list of records in the result becomes a sheet; scalar fields of a dict go on a 'Summary' sheet."""
    if isinstance(result, list):
        if result and isinstance(result[0], dict):
            sheets = [(name, [_flatten(r) for r in result])]
            # one level down, e.g. race cards -> races, races -> runners
            for key in ("races", "runners", "lines", "changes", "openInvoices", "results"):
                nested = [dict(_flatten({k: v for k, v in r.items() if not isinstance(v, list)}, "parent."), **_flatten(x))
                          for r in result for x in (r.get(key) or []) if isinstance(x, dict)]
                if nested:
                    sheets.append((key, nested))
            return sheets
        return [(name, [{"value": v} for v in result])]
    if isinstance(result, dict):
        summary = {k: v for k, v in result.items() if not isinstance(v, list)}
        sheets: list[tuple[str, list[dict[str, Any]]]] = []
        if summary:
            sheets.append(("Summary", [_flatten(summary)]))
        for k, v in result.items():
            if isinstance(v, list) and v:
                sheets.extend(tables(v, k))
        return sheets or [("Summary", [_flatten(result)])]
    return [(name, [{"value": result}])]


def workbook_bytes(tool_name: str, arguments: Any, created_at: datetime, result: Any) -> bytes:
    wb = Workbook()
    wb.remove(wb.active)
    used: set[str] = set()
    for title, rows in tables(result, tool_name):
        sheet_name = _sheet_name(title, used)
        ws = wb.create_sheet(sheet_name)
        ws["A1"] = f"Rollingstone Turf Club - {tool_name}"
        ws["A1"].font = TITLE_FONT
        ws["A2"] = f"Arguments: {json.dumps(arguments, default=str)}   Retrieved: {created_at:%Y-%m-%d %H:%M} UTC"
        ws["A2"].font = Font(italic=True, color="66708A")
        columns: list[str] = []
        for r in rows:
            for k in r:
                if k not in columns:
                    columns.append(k)
        for c, col in enumerate(columns, start=1):
            cell = ws.cell(row=4, column=c, value=col)
            cell.font = Font(bold=True, color="FFFFFF")
            cell.fill = HEADER_FILL
            cell.alignment = Alignment(vertical="center")
        for r_idx, r in enumerate(rows, start=5):
            for c, col in enumerate(columns, start=1):
                ws.cell(row=r_idx, column=c, value=_cell(r.get(col)))
        for c, col in enumerate(columns, start=1):
            width = max([len(str(col))] + [len(str(r.get(col) or "")) for r in rows[:200]])
            ws.column_dimensions[get_column_letter(c)].width = min(max(width + 2, 8), 60)
        ws.freeze_panes = "A5"
        if columns:
            ws.auto_filter.ref = f"A4:{get_column_letter(len(columns))}{max(4 + len(rows), 5)}"
    buf = io.BytesIO()
    wb.save(buf)
    return buf.getvalue()


def _cell(v: Any) -> Any:
    if isinstance(v, bool):
        return "yes" if v else "no"
    if isinstance(v, (int, float)) or v is None:
        return v
    return str(v)


def _sheet_name(title: str, used: set[str]) -> str:
    base = "".join(ch for ch in str(title) if ch not in "[]:*?/\\")[:28] or "Sheet"
    name, n = base, 2
    while name.lower() in used:
        name, n = f"{base[:26]}_{n}", n + 1
    used.add(name.lower())
    return name
