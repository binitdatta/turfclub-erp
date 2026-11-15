"""Token usage and cost of one Messages API call, from LangChain's usage_metadata."""
from __future__ import annotations

from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal
from typing import Any

MTOK = Decimal(1_000_000)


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
