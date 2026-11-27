#!/usr/bin/env python3
"""Generates keycloak/turfclub-realm.json (Keycloak 26.x realm import).

Run:  python3 generate_realm.py   (writes turfclub-realm.json next to this file)

Design
  * ONE realm "turfclub" shared by every microservice.
  * turfclub-web  : PUBLIC client, Authorization Code + PKCE (S256 enforced) used by every
                    Spring Boot Thymeleaf UI (redirect URIs for every service port).
  * svc-<module>  : CONFIDENTIAL clients, client-credentials only (service accounts) used for
                    service-to-service REST calls (e.g. accounting events -> Finance GL).
  * Realm roles   : <MODULE>_VIEW / <MODULE>_MANAGE (MANAGE is a composite of VIEW),
                    TC_ADMIN (composite of every MANAGE), TC_AUDITOR (composite of every VIEW),
                    SVC_GL_POST and SVC_READ for service accounts.
  * Every token carries a flat "roles" claim (realm roles, composites expanded) and the
    audience "turfclub-api" which every resource server validates.
"""
import json
import pathlib

REALM = "turfclub"
PASSWORD = "Passw0rd!"

# code, display, service artifact, port, service client id
MODULES = [
    ("CORE", "Enterprise Core", "core-service", 8101, "svc-core"),
    ("GL", "General Ledger", "finance-gl-service", 8102, "svc-gl"),
    ("HORSE", "Horse Registry", "horse-registry-service", 8103, "svc-horse"),
    ("PARTICIPANT", "Jockeys, Owners & Trainers", "racing-participants-service", 8104, "svc-participants"),
    ("RACING", "Race Operations", "racing-operations-service", 8105, "svc-racing"),
    ("WAGERING", "Wagering", "wagering-service", 8106, "svc-wagering"),
    ("PRIZE", "Prize Distribution", "prizes-settlement-service", 8107, "svc-prizes"),
    ("MEMBERSHIP", "Club Membership", "membership-service", 8108, "svc-membership"),
    ("HOSPITALITY", "Restaurants, Reservations & Events", "hospitality-service", 8109, "svc-hospitality"),
    ("INVENTORY", "Inventory Control", "inventory-service", 8110, "svc-inventory"),
    ("PROCUREMENT", "Purchasing", "procurement-service", 8111, "svc-procurement"),
    ("AP", "Accounts Payable", "finance-ap-service", 8112, "svc-ap"),
    ("AR", "Accounts Receivable", "finance-ar-service", 8113, "svc-ar"),
    ("TREASURY", "Treasury", "treasury-service", 8114, "svc-treasury"),
]
CHATBOT_PORT = 8120
WORKFORCE_PORT = 8121

# AI Workforce (workforce/, port 8121): one confidential client per AI employee, least privilege -
# SVC_READ for the read APIs plus only the one write role that employee's job needs.
AI_EMPLOYEES = [
    # client id, name, write roles
    ("ai-replenisher", "AI Stores Replenisher", ["SVC_REQUISITION_CREATE"]),
    ("ai-collections", "AI Collections Officer", ["SVC_ACCOUNT_HOLD"]),
    ("ai-steward-aide", "AI Raceday Steward's Aide", ["SVC_ENTRY_SCRATCH"]),
    ("ai-ap-clerk", "AI Accounts Payable Clerk", ["SVC_AP_INVOICE_STATUS"]),
    ("ai-reconciler", "AI Treasury Reconciler", ["SVC_BANK_RECON"]),
    ("ai-membership", "AI Membership Officer", ["SVC_MEMBER_SUSPEND"]),
    ("ai-licensing", "AI Licensing Officer", []),            # read only: it writes letters, never to the ERP
    ("ai-events", "AI Events Coordinator", []),              # read only
]
AI_WRITE_ROLES = [
    ("SVC_REQUISITION_CREATE", "Service account may create and submit purchase requisitions (POST /api/v1/requisitions)"),
    ("SVC_ACCOUNT_HOLD", "Service account may place or lift an account hold (POST /api/v1/parties/{id}/status)"),
    ("SVC_ENTRY_SCRATCH", "Service account may scratch a race entry (POST /api/v1/races/{raceId}/entries/{entryId}/scratch)"),
    ("SVC_AP_INVOICE_STATUS", "Service account may approve / reopen / void a supplier invoice (POST /api/v1/invoices/{id}/status)"),
    ("SVC_BANK_RECON", "Service account may match bank statement lines and send bank charges to the GL "
                       "(POST /api/v1/reconciliations/{id}/matches, /api/v1/bank-transactions/{id}/post-to-gl)"),
    ("SVC_MEMBER_SUSPEND", "Service account may suspend a membership (POST /api/v1/members/{id}/suspend)"),
]

# Service clients that are allowed to post accounting events to the GL (everything but GL itself)
GL_POSTERS = [m[4] for m in MODULES if m[0] != "GL"]

USERS = [
    # username, first, last, roles
    ("tcadmin", "Turf", "Admin", ["TC_ADMIN"]),
    ("auditor", "Ada", "Auditor", ["TC_AUDITOR"]),
    ("coreadmin", "Cora", "Core", ["CORE_MANAGE"]),
    ("registrar", "Rhys", "Registrar", ["HORSE_MANAGE", "PARTICIPANT_MANAGE", "CORE_VIEW"]),
    ("steward", "Stella", "Steward", ["RACING_MANAGE", "HORSE_VIEW", "PARTICIPANT_VIEW", "CORE_VIEW"]),
    ("tote", "Tobias", "Tote", ["WAGERING_MANAGE", "PRIZE_MANAGE", "RACING_VIEW", "CORE_VIEW"]),
    ("memberdesk", "Mia", "Members", ["MEMBERSHIP_MANAGE", "HOSPITALITY_VIEW", "CORE_VIEW"]),
    ("hospitality", "Hugo", "Hospitality", ["HOSPITALITY_MANAGE", "MEMBERSHIP_VIEW", "INVENTORY_VIEW", "CORE_VIEW"]),
    ("storekeeper", "Sam", "Stores", ["INVENTORY_MANAGE", "PROCUREMENT_VIEW", "CORE_VIEW"]),
    ("buyer", "Bianca", "Buyer", ["PROCUREMENT_MANAGE", "INVENTORY_VIEW", "CORE_VIEW"]),
    ("accountant", "Arjun", "Accounts", ["GL_MANAGE", "AP_MANAGE", "AR_MANAGE", "TREASURY_MANAGE", "CORE_VIEW"]),
]


def realm_role_mapper():
    return {
        "name": "realm-roles-flat",
        "protocol": "openid-connect",
        "protocolMapper": "oidc-usermodel-realm-role-mapper",
        "consentRequired": False,
        "config": {
            "multivalued": "true",
            "claim.name": "roles",
            "jsonType.label": "String",
            "id.token.claim": "true",
            "access.token.claim": "true",
            "userinfo.token.claim": "true",
            "introspection.token.claim": "true",
        },
    }


def audience_mapper():
    return {
        "name": "turfclub-api-audience",
        "protocol": "openid-connect",
        "protocolMapper": "oidc-audience-mapper",
        "consentRequired": False,
        "config": {
            "included.custom.audience": "turfclub-api",
            "id.token.claim": "false",
            "access.token.claim": "true",
            "introspection.token.claim": "true",
        },
    }


def build():
    roles = []
    for code, display, *_ in MODULES:
        roles.append({"name": f"{code}_VIEW", "description": f"{display} - view"})
        roles.append({
            "name": f"{code}_MANAGE",
            "description": f"{display} - create/update/approve",
            "composite": True,
            "composites": {"realm": [f"{code}_VIEW"]},
        })
    roles.append({
        "name": "TC_ADMIN",
        "description": "Turf Club super administrator",
        "composite": True,
        "composites": {"realm": [f"{m[0]}_MANAGE" for m in MODULES]},
    })
    roles.append({
        "name": "TC_AUDITOR",
        "description": "Read-only access to every module",
        "composite": True,
        "composites": {"realm": [f"{m[0]}_VIEW" for m in MODULES]},
    })
    roles.append({"name": "SVC_GL_POST", "description": "Service account may post accounting events to the GL"})
    roles.append({"name": "SVC_READ", "description": "Service account may call read-only APIs"})
    for name, description in AI_WRITE_ROLES:
        roles.append({"name": name, "description": description})

    ports = [m[3] for m in MODULES] + [CHATBOT_PORT, WORKFORCE_PORT]
    web_client = {
        "clientId": "turfclub-web",
        "name": "Turf Club ERP Web (all module UIs)",
        "enabled": True,
        "publicClient": True,
        "protocol": "openid-connect",
        "standardFlowEnabled": True,
        "implicitFlowEnabled": False,
        "directAccessGrantsEnabled": False,
        "serviceAccountsEnabled": False,
        "frontchannelLogout": True,
        "redirectUris": [f"http://localhost:{p}/*" for p in ports],
        "webOrigins": ["+"],
        "attributes": {
            "pkce.code.challenge.method": "S256",
            "post.logout.redirect.uris": "+",
        },
        "protocolMappers": [realm_role_mapper(), audience_mapper()],
    }

    clients = [web_client]
    for code, display, artifact, port, svc in MODULES:
        clients.append(service_client(svc, f"{display} service account"))
    clients.append(service_client("svc-chatbot", "LangGraph chatbot service account"))
    for client_id, name, _ in AI_EMPLOYEES:
        clients.append(service_client(client_id, f"{name} (AI Workforce)"))

    users = []
    for username, first, last, user_roles in USERS:
        users.append({
            "username": username,
            "enabled": True,
            "emailVerified": True,
            "firstName": first,
            "lastName": last,
            "email": f"{username}@rstc.example",
            "credentials": [{"type": "password", "value": PASSWORD, "temporary": False}],
            "realmRoles": user_roles,
        })
    for code, display, artifact, port, svc in MODULES:
        svc_roles = ["SVC_READ"] + (["SVC_GL_POST"] if svc in GL_POSTERS else [])
        users.append(service_account_user(svc, svc_roles))
    users.append(service_account_user("svc-chatbot", ["SVC_READ"]))
    for client_id, _, write_roles in AI_EMPLOYEES:
        users.append(service_account_user(client_id, ["SVC_READ", *write_roles]))

    return {
        "realm": REALM,
        "displayName": "Rollingstone Turf Club",
        "enabled": True,
        "sslRequired": "external",
        "registrationAllowed": False,
        "loginWithEmailAllowed": True,
        "duplicateEmailsAllowed": False,
        "resetPasswordAllowed": True,
        "rememberMe": True,
        "bruteForceProtected": True,
        "accessTokenLifespan": 300,
        "ssoSessionIdleTimeout": 1800,
        "ssoSessionMaxLifespan": 36000,
        "roles": {"realm": roles},
        "clients": clients,
        "users": users,
    }


def service_client(client_id, name):
    return {
        "clientId": client_id,
        "name": name,
        "enabled": True,
        "publicClient": False,
        "clientAuthenticatorType": "client-secret",
        "secret": f"{client_id}-secret",
        "protocol": "openid-connect",
        "standardFlowEnabled": False,
        "implicitFlowEnabled": False,
        "directAccessGrantsEnabled": False,
        "serviceAccountsEnabled": True,
        "protocolMappers": [realm_role_mapper(), audience_mapper()],
    }


def service_account_user(client_id, roles):
    return {
        "username": f"service-account-{client_id}",
        "enabled": True,
        "serviceAccountClientId": client_id,
        "realmRoles": roles,
    }


if __name__ == "__main__":
    out = pathlib.Path(__file__).with_name("turfclub-realm.json")
    out.write_text(json.dumps(build(), indent=2))
    print(f"wrote {out}")
