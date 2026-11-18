import time

import pytest

from workforce.app.auth import pkce
from workforce.app.auth.session import roles_from_claims


def test_challenge_matches_rfc7636_example():
    assert pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk") == "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"


def test_verifier_length_and_alphabet():
    v = pkce.new_verifier()
    assert 43 <= len(v) <= 128
    assert all(c.isalnum() or c in "-._~" for c in v)


def test_state_round_trip_and_tamper():
    state = pkce.dump_state("k", "verifier", "nonce", "/?x=1")
    data = pkce.load_state("k", state)
    assert data == {"cv": "verifier", "n": "nonce", "next": "/?x=1"}
    with pytest.raises(pkce.StateError):
        pkce.load_state("other-key", state)
    with pytest.raises(pkce.StateError):
        pkce.load_state("k", state[:-2] + ("AA" if not state.endswith("AA") else "BB"))
    with pytest.raises(pkce.StateError):
        pkce.load_state("k", None)


def test_state_expires():
    state = pkce.dump_state("k", "v", "n", "/")
    time.sleep(1.1)
    with pytest.raises(pkce.StateError):
        pkce.load_state("k", state, max_age=0)


@pytest.mark.parametrize("target,expected", [
    ("/usage", "/usage"), ("https://evil.example/", "/"), ("//evil.example", "/"), ("evil", "/"), (None, "/"), ("/\\evil", "/")])
def test_safe_next(target, expected):
    assert pkce.safe_next(target) == expected


def test_roles_from_flat_claim_and_fallback():
    assert roles_from_claims({"roles": ["AP_VIEW", "offline_access", "TC_ADMIN"]}) == {"AP_VIEW", "TC_ADMIN"}
    assert roles_from_claims({"realm_access": {"roles": ["GL_MANAGE", "uma_authorization"]}}) == {"GL_MANAGE"}
