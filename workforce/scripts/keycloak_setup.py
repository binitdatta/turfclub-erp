#!/usr/bin/env python3
"""Adds the AI Workforce to an EXISTING turfclub realm (Keycloak's --import-realm skips a realm that already exists, so
a realm imported before Stage 10 lacks it). Idempotent - safe to run again.

  * the AI write roles: SVC_REQUISITION_CREATE, SVC_ACCOUNT_HOLD, SVC_ENTRY_SCRATCH, SVC_AP_INVOICE_STATUS,
    SVC_BANK_RECON, SVC_MEMBER_SUSPEND
  * one confidential client per AI employee - ai-replenisher, ai-collections, ai-steward-aide, ai-ap-clerk,
    ai-reconciler, ai-membership, ai-licensing, ai-events (client credentials, secret <client>-secret), with the same
    protocol mappers as the other service clients (flat roles claim, ERP audience)
  * their service accounts get SVC_READ + at most one write role (ai-licensing and ai-events: SVC_READ only)
  * http://localhost:8121/* as a redirect URI of turfclub-web (people sign in to the workforce app with PKCE)
  * then it proves it: a client-credentials token for each AI employee, and the roles inside it

usage (from turfclub-erp/workforce):  .venv/bin/python scripts/keycloak_setup.py
settings: KEYCLOAK_URL (http://localhost:8080), KEYCLOAK_REALM (turfclub),
          KEYCLOAK_ADMIN_USER (binitadmin), KEYCLOAK_ADMIN_PASSWORD (password) - the docker-compose bootstrap admin.
"""
from __future__ import annotations

import base64
import importlib.util
import json
import os
import sys
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parents[2]
KC = os.environ.get("KEYCLOAK_URL", "http://localhost:8080").rstrip("/")
REALM = os.environ.get("KEYCLOAK_REALM", "turfclub")
ADMIN = os.environ.get("KEYCLOAK_ADMIN_USER", "binitadmin")
PASSWORD = os.environ.get("KEYCLOAK_ADMIN_PASSWORD", "password")
WORKFORCE_REDIRECT = os.environ.get("WORKFORCE_REDIRECT", "http://localhost:8121/*")


def load_realm_generator():
    path = ROOT / "keycloak" / "generate_realm.py"
    spec = importlib.util.spec_from_file_location("generate_realm", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def die(message: str) -> None:
    print(f"ERROR: {message}")
    sys.exit(1)


class Admin:
    def __init__(self):
        try:
            r = requests.post(f"{KC}/realms/master/protocol/openid-connect/token", timeout=15,
                              data={"grant_type": "password", "client_id": "admin-cli", "username": ADMIN, "password": PASSWORD})
        except requests.RequestException as e:
            die(f"Keycloak is not reachable at {KC} ({e.__class__.__name__}). Is it running?")
        if r.status_code != 200:
            die(f"Keycloak refused the admin login {ADMIN} (HTTP {r.status_code}). Set KEYCLOAK_ADMIN_USER / KEYCLOAK_ADMIN_PASSWORD.")
        self.s = requests.Session()
        self.s.headers["Authorization"] = f"Bearer {r.json()['access_token']}"
        self.base = f"{KC}/admin/realms/{REALM}"

    def get(self, path, **params):
        r = self.s.get(self.base + path, params=params, timeout=15)
        r.raise_for_status()
        return r.json()

    def send(self, method, path, body=None, ok=(200, 201, 204)):
        r = self.s.request(method, self.base + path, json=body, timeout=15)
        if r.status_code not in ok:
            die(f"{method} {path} -> HTTP {r.status_code}: {r.text[:300]}")
        return r


def main() -> None:
    gen = load_realm_generator()
    admin = Admin()
    try:
        admin.get("")
    except requests.HTTPError:
        die(f"The realm {REALM} does not exist - start Keycloak with --import-realm first.")

    # 1. realm roles
    existing = {r["name"] for r in admin.get("/roles", max=500)}
    for name, description in gen.AI_WRITE_ROLES:
        if name in existing:
            print(f"role    {name}: exists")
        else:
            admin.send("POST", "/roles", {"name": name, "description": description})
            print(f"role    {name}: created")

    # 2. clients + service-account roles
    for client_id, name, write_roles in gen.AI_EMPLOYEES:
        found = admin.get("/clients", clientId=client_id)
        if found:
            uuid = found[0]["id"]
            print(f"client  {client_id}: exists")
        else:
            admin.send("POST", "/clients", gen.service_client(client_id, f"{name} (AI Workforce)"))
            uuid = admin.get("/clients", clientId=client_id)[0]["id"]
            print(f"client  {client_id}: created (secret {client_id}-secret)")
        user = admin.get(f"/clients/{uuid}/service-account-user")
        have = {r["name"] for r in admin.get(f"/users/{user['id']}/role-mappings/realm")}
        wanted = ["SVC_READ", *write_roles]
        missing = [admin.get(f"/roles/{r}") for r in wanted if r not in have]
        if missing:
            admin.send("POST", f"/users/{user['id']}/role-mappings/realm", missing)
        print(f"        {user['username']}: roles {', '.join(wanted)}" + (" (added)" if missing else ""))

    # 3. turfclub-web may redirect back to the workforce app
    web = admin.get("/clients", clientId="turfclub-web")
    if not web:
        die("The realm has no turfclub-web client.")
    web = web[0]
    if WORKFORCE_REDIRECT not in (web.get("redirectUris") or []):
        web["redirectUris"] = [*(web.get("redirectUris") or []), WORKFORCE_REDIRECT]
        admin.send("PUT", f"/clients/{web['id']}", web)
        print(f"client  turfclub-web: added redirect {WORKFORCE_REDIRECT}")
    else:
        print(f"client  turfclub-web: redirect {WORKFORCE_REDIRECT} already there")

    # 4. prove it
    token_url = f"{KC}/realms/{REALM}/protocol/openid-connect/token"
    for client_id, _, write_roles in gen.AI_EMPLOYEES:
        r = requests.post(token_url, data={"grant_type": "client_credentials"}, auth=(client_id, f"{client_id}-secret"), timeout=15)
        if r.status_code != 200:
            die(f"{client_id} could not get a token (HTTP {r.status_code}): {r.text[:200]}")
        payload = r.json()["access_token"].split(".")[1]
        claims = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        roles = sorted(x for x in claims.get("roles") or (claims.get("realm_access") or {}).get("roles", []) if x.startswith("SVC_"))
        ok = all(w in roles for w in ["SVC_READ", *write_roles])
        print(f"token   {client_id}: {'OK' if ok else 'MISSING ROLES'} - {claims.get('preferred_username')} {roles}")
        if not ok:
            sys.exit(1)
    print("Keycloak is ready for the AI Workforce.")


if __name__ == "__main__":
    main()
