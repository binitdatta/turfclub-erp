from decimal import Decimal
from types import SimpleNamespace

from turfbot.agent.usage import Usage
from turfbot.config import Config


def msg(meta):
    return SimpleNamespace(usage_metadata=meta)


def test_uncached_input_excludes_cache_reads_and_writes():
    u = Usage.from_message(msg({"input_tokens": 3420, "output_tokens": 80,
                                "input_token_details": {"cache_read": 3000, "cache_creation": 400}}))
    assert (u.input_tokens, u.cache_read_tokens, u.cache_creation_tokens, u.output_tokens) == (20, 3000, 400, 80)


def test_ttl_split_cache_writes_are_counted():
    u = Usage.from_message(msg({"input_tokens": 3120, "output_tokens": 10,
                                "input_token_details": {"cache_read": 0, "cache_creation": 0, "ephemeral_5m_input_tokens": 3000,
                                                        "ephemeral_1h_input_tokens": 0}}))
    assert (u.input_tokens, u.cache_creation_tokens) == (120, 3000)


def test_cost_uses_the_four_prices():
    cfg = Config()
    u = Usage(input_tokens=1_000_000, output_tokens=1_000_000, cache_creation_tokens=1_000_000, cache_read_tokens=1_000_000)
    assert u.cost(cfg) == Decimal("22.050000")  # 3.00 + 15.00 + 3.75 + 0.30
    assert Usage.from_message(msg(None)) == Usage()
