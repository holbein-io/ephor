# ADR-012: The API authenticates every request with OIDC

## Status

Accepted - Implemented for the API, compose, Helm and the scanner. Open: ephor-tui login, deployment (work items 4 and 6)

## Date

2026-12-19

## Context

Today the API does not authenticate anything itself.

- **It trusts headers.** `OAuth2ProxyAuthFilter` builds the user from `X-Forwarded-User`,
  `X-Forwarded-Email` and `X-Forwarded-Groups`. Whoever can reach the API without passing
  the proxy can set those headers and be any user in any group.
- **Most endpoints check nothing.** `@RequireAuth` is on three controllers (audit,
  comments, users). Vulnerabilities, triage, remediations, SBOM, dashboard and scans have
  no check, so they answer requests that carry no user at all.
- **Ingest is open.** `POST /scans/ingest` and the SBOM ingest accept any caller. The
  scanner's `EPHOR_AUTH_HEADER` / `EPHOR_AUTH_VALUE` are sent but never checked.
- **Roles are fixed group names** (`ephor-admins`, `ephor-analysts`, ...) in
  `Role.GROUP_MAPPING`.

This was tolerable while the API was only reachable through the oauth2-proxy sidecar. It
is not with the planned topology: the dashboard and API on the production cluster, the
scanner on another cluster calling the API over a Route, and ephor-tui calling the API
from a workstation. The identity provider moves to Microsoft Entra ID, but Ephor is open
source, so nothing may be specific to it.

## Decision

The API becomes an OIDC resource server. Every request carries a bearer token that the API
validates itself.

### Validation

- Spring Security's OAuth2 resource server validates the JWT signature against the
  issuer's keys, and checks issuer, audience and expiry.
- Configuration is the issuer URL and the accepted audience. Any OIDC provider works;
  Entra ID is the first one tested, Keycloak stays the one in the compose setup.
- **Deny by default.** Every endpoint needs a valid token, except health probes and the
  endpoint that tells the dashboard how to log in. A forgotten annotation fails closed.
- `OAuth2ProxyAuthFilter` is deleted. Forwarded identity headers are ignored.

### Roles

- The claim that carries groups or roles is configurable (default `groups`), and so is
  the mapping from claim values to Ephor roles. Entra emits group object ids or app
  roles, not names, so the fixed names in `Role.GROUP_MAPPING` become the default mapping
  instead of the only one.
- The username claim is configurable (default `preferred_username`), because it is what
  the audit log records. Tokens of machine clients may not have it; the fallback is
  `azp`, then `sub`.
- Every controller declares the permission it needs: view permissions for reads, manage
  permissions for writes.

### Clients

| Client | How it gets a token |
|--------|---------------------|
| Dashboard | oauth2-proxy keeps doing the browser login and forwards the user's token as a bearer header (`--pass-authorization-header`) |
| Scanner | OIDC client credentials against the same provider. A new `INGEST_SCANS` permission is the only one its role has |
| ephor-tui | A user token as bearer. The existing `-token-cmd` covers this at first (for Entra, the `az` CLI). A built-in login follows in that repository: the client opens the provider's login in the browser (or shows a device code), then stores and refreshes the token itself |

There are no Ephor-issued tokens. One validation path serves all three clients, and
credentials are issued, rotated and revoked by the identity provider.

### Client authentication to the provider

How a client proves itself to the identity provider when it fetches a token is separate
from how the API validates that token. The API holds no credential and is not affected.

The scanner supports two methods for client credentials:

- **Client secret.**
- **Certificate** (`private_key_jwt`): the scanner signs a short-lived assertion with the
  certificate's private key, and the provider checks it against the uploaded public
  certificate. No shared secret exists. This is standard OIDC, so it is not specific to
  Entra; Keycloak calls it "Signed JWT".
  Checked against Entra: the token is the same as with a secret (issuer, audience,
  `roles`), so the API cannot and need not tell the two apart.

Checked with the scanner's own token code, RSA certificate, assertion signed `RS256` with
an `x5t` header: Entra issues the token with a secret and with the certificate, and
Keycloak (client set to "Signed JWT") does too, followed by an accepted ingest. EC keys
are covered by unit tests only. Microsoft's documentation recommends `PS256` and
`x5t#S256`; neither is implemented.

The assertion's audience is the provider's token endpoint. It is configurable, for
installations that reach the provider through a gateway under a different URL.

oauth2-proxy authenticates with a client secret when it completes the browser login.
Whether it can use a certificate instead is not checked.

### Development mode

`AUTH_DEV_ENABLED` keeps injecting a development user, so `docker compose up` works
without an identity provider. Startup logs a warning when it is on.

## Required provider and proxy configuration

A check against Keycloak (the development realm) and against an Entra ID tenant, both
with oauth2-proxy v7.6.0, confirmed the two token paths and showed the settings without
which they fail.

```
 Browser --login--> oauth2-proxy --Authorization: Bearer <ID token>-----+
                        |  ^                                            |
                 login, |  | refresh before                             v
                refresh v  | the token expires                   +-------------+
                  +-------------------+                          |     API     |
                  | Identity provider |<--- fetch signing keys --| validates:  |
                  +-------------------+                          | signature   |
                        ^  |                                     | iss, aud    |
     client credentials |  | access token                        | exp         |
                        |  v                                     +-------------+
                     Scanner ------Authorization: Bearer <access token>-----^
```

Both tokens carried the same issuer and audience, `preferred_username` and `groups`:

| | User, through oauth2-proxy | Scanner, client credentials |
|---|---|---|
| `iss` | `http://localhost:8180/realms/ephor` | same |
| `aud` | `ephor-app` | `ephor-app` |
| `preferred_username` | `admin` | `service-account-ephor-scanner` |
| `groups` | `ephor-admins` | `ephor-scanners` |

### 1. The scanner's token needs the audience and a group

A client credentials token carries neither the API's audience nor any group unless the
provider is told to add them. Without them the API rejects it. In Keycloak the scanner
client needs a service account, two mappers, and its service account in a group:

```json
{
  "clientId": "ephor-scanner",
  "publicClient": false,
  "serviceAccountsEnabled": true,
  "standardFlowEnabled": false,
  "protocolMappers": [
    { "name": "audience", "protocol": "openid-connect",
      "protocolMapper": "oidc-audience-mapper",
      "config": { "included.client.audience": "ephor-app", "access.token.claim": "true" } },
    { "name": "groups", "protocol": "openid-connect",
      "protocolMapper": "oidc-group-membership-mapper",
      "config": { "full.path": "false", "access.token.claim": "true", "claim.name": "groups" } }
  ]
}
```

The service account user `service-account-ephor-scanner` is a member of the group
`ephor-scanners`, which the role mapping gives `INGEST_SCANS` and nothing else. This goes
into the development realm file. For Entra see below.

### 2. The proxy must refresh the token it forwards

The forwarded ID token is short-lived (five minutes by default in Keycloak). oauth2-proxy
does not refresh it unless told to, and keeps forwarding the expired one while the browser
session is still valid. Measured with a 30 second token lifetime:

| `--cookie-refresh` | Forwarded token after 45 seconds |
|---|---|
| not set | expired 15 seconds ago, the API would answer 401 |
| `15s` | refreshed, valid for 30 seconds |

oauth2-proxy therefore runs with:

```
--pass-authorization-header=true    # forward the ID token as Authorization: Bearer
--cookie-refresh=<shorter than the token lifetime>
```

The compose file and the Helm documentation set both. The dashboard treats a 401 as
"log in again", for the case that a refresh fails.

### 3. Entra ID

The same check against an Entra tenant, with two app registrations (`ephor` for the
dashboard and API, `ephor-scanner` for the scanner):

| | User, through oauth2-proxy | Scanner, client credentials |
|---|---|---|
| `iss` | `https://login.microsoftonline.com/<tenant>/v2.0` | same |
| `aud` | client id of `ephor` | same |
| `preferred_username` | the user's sign-in name | absent; `azp` is the scanner's client id |
| `roles` | `Ephor.Admins` | `Ephor.Scanners` |
| `groups` | group object ids | absent |

What it takes on the Entra side:

- **`ephor`**: a Web redirect URI for the proxy, a client secret, an application ID URI
  (`api://<client id>`), and two app roles: one for users, one with allowed member type
  Applications for the scanner. Users are assigned the user role under Enterprise
  applications.
- **`ephor-scanner`**: a client secret, and the scanner app role of `ephor` added as an
  Application permission with admin consent. It requests the scope
  `api://<client id of ephor>/.default`.
- **`requestedAccessTokenVersion: 2`** in the manifest of `ephor`. Without it the scanner
  gets a version 1 token with issuer `https://sts.windows.net/<tenant>/` and audience
  `api://<client id>`, which match neither the user token nor the configured issuer.

Three things follow for the API:

- **App roles, not groups.** `roles` carries readable values for users and for the
  scanner. `groups` carries object ids and is absent for the scanner. On Entra the role
  claim is set to `roles`.
- **A username fallback.** A scanner token has no `preferred_username`. When the
  configured username claim is missing, the API uses `azp`, then `sub`.
- **The ID token is the one to validate.** The access token oauth2-proxy also holds is
  issued for Microsoft Graph and cannot be validated by Ephor.

## Work items

1. **API**: resource server configuration, deny by default, claim and role mapping,
   permissions on every controller, `INGEST_SCANS`, removal of the header filter.
2. **Compose and Helm**: issuer and audience settings, oauth2-proxy forwarding and
   refreshing the bearer token, Keycloak realm with the scanner client and its group.
3. **Scanner** (ephor-scanner): fetch a client credentials token, with a client secret
   or a certificate, and send it; drop `EPHOR_AUTH_HEADER` / `EPHOR_AUTH_VALUE`.
4. **ephor-tui**: document token retrieval for Entra and Keycloak.
5. **Documentation**: setup for Entra ID and Keycloak, and the upgrade note.
6. **Deployment**: Entra app registrations, then the Route for the scanner. The Route
   goes live only after item 1 is deployed.

## Out of scope

- **Login in the dashboard itself** (authorization code with PKCE, no proxy). Fewer
  moving parts, but a larger frontend change. It can replace the proxy later without
  touching the API.
- **The user directory providers** (Keycloak, internal) used for assignment
  lookups. Whether they survive is part of ADR-009's open question on RBAC.
- **Per-namespace or per-cluster authorization.**

## Consequences

**Positive**
- Reaching the API is no longer enough to use it; the Route can be exposed.
- One mechanism for browser, scanner and terminal client.
- No credential storage, rotation or revocation logic in Ephor.

**Negative / risks**
- Breaking for every installation: a deployment that relied on forwarded headers must
  configure an issuer and reconfigure its proxy. Part of 1.0.0.
- GitHub login is gone. GitHub issues no token the API can validate, so the GitHub compose
  setup and the GitHub user directory are removed.
- Authentication on needs an identity provider. Installations without one can only run
  in development mode, which is not safe to expose.
- The scanner needs a client registration and network access to the identity provider.
- The accepted audience is the client id, because the forwarded token is the ID token.
- Two settings outside Ephor decide whether authentication works at all: the scanner
  client's mappers and the proxy's refresh interval. Both fail late and look like an
  Ephor bug, so they need to be in the setup documentation.
- The Entra check ran in a personal tenant. Access policies and the claim setup of a
  corporate tenant can differ and are not covered by it.

## Alternatives considered

- **A static shared token for ingest** - rejected: a second credential system with its own
  storage and rotation. Simpler for installations without an identity provider, which is
  the reason to revisit it if such users appear.
- **Ephor-issued API tokens** for the scanner and ephor-tui - rejected for the same
  reason; it was the fallback while only the OpenShift proxy was available.
- **Keep trusting the proxy and restrict network access to the API** - rejected: the
  scanner and ephor-tui do not come through the proxy, and a network policy is the only
  thing between a caller and admin rights.
- **OpenShift token delegation** (`--openshift-delegate-urls`) - rejected: specific to
  OpenShift, and blocked by the platform.
