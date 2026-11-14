# Keycloak realm `turfclub`

`turfclub-realm.json` is generated - edit `generate_realm.py` and run `python3 generate_realm.py`.
Verified on Keycloak **26.8.1**: import, client-credentials token (`roles` + `aud=turfclub-api`),
PKCE login (composite roles expanded into the ID token), and rejection of a login without PKCE.

| Client | Type | Flow | Notes |
|---|---|---|---|
| `turfclub-web` | public | Authorization Code + PKCE S256 (enforced) | redirect URIs `http://localhost:8101..8114/*`, `8120/*` |
| `svc-<module>` (14) | confidential, secret `svc-<module>-secret` | client credentials | service accounts get `SVC_READ` (+ `SVC_GL_POST` for every module except GL) |
| `svc-chatbot` | confidential | client credentials | `SVC_READ` |

Every client has two protocol mappers: realm roles -> flat `roles` claim (ID, access, userinfo) and
audience `turfclub-api` on access tokens.

Quick token test:
```bash
curl -s -d grant_type=client_credentials -d client_id=svc-racing -d client_secret=svc-racing-secret \
  http://localhost:8080/realms/turfclub/protocol/openid-connect/token
```
Re-importing over an existing realm: delete the realm in the admin console first (import strategy is IGNORE_EXISTING).
