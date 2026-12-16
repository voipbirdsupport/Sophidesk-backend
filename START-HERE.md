# Sophidesk V2

**Read [V2-UPGRADE.md](V2-UPGRADE.md) first.** V2 extends the V1.9 Updated source. The retained notes below describe the
original features; V2 ownership, filtering and migration rules supersede earlier guidance.

# Sophidesk Backend V1.7 — customer profiles and identity matching

**Current release:** use with Frontend V1.7. Based on Backend V1.6.1, including the independent Graph email import and
reply-routing fixes. Back up PostgreSQL, stop the old backend, preserve the existing `.env`, database, encryption key,
Graph authorization and cursor. Flyway V13 adds the customer master and unique normalized contact identifiers; V1–V12
are unchanged. Do not reset the existing queue or recreate the database.
See [Customer profiles](docs/CUSTOMER-PROFILES.md).

Run JDK 21 `mvn clean verify`, then `mvn spring-boot:run`. Build Frontend V1.7 with `npm install`, `npm test`,
`npm run build`; serve built assets with Nginx and HTTPS for live credentials. Vite remains localhost-only. The V27 CRM
XML remains unchanged. No WebSockets or extra services.

**Validation:** source parsing and isolated policy tests passed; full dependency-resolved Maven/Vite builds, Flyway
execution and end-to-end tests are pending. See VERIFICATION.md.

---

## Historical release notes (V1.7 instructions above take precedence)

# Sophidesk Backend V1.6.1 — email import hotfix

**Upgrade:** Pair with existing Frontend V1.6. Stop V1.6, back up PostgreSQL and preserve your local `.env`, database
settings and encryption key. No new Flyway migration or Microsoft authorization is required. Existing queued mail is
retried by the worker; do not reset Graph cursors or modify queue statuses.

- Import mail into tickets without requiring A&S. A healthy configured lookup still resolves identity before routing;
  missing, failing or malformed lookup falls back to email-only ingestion.
- Pending email classification uses existing `classification_jobs` and retries when A&S email lookup is configured.
  No-match is not assumed.
- Graph-origin messages are eligible for replies, subject to existing account and access checks.
- Email import and Graph staging log counts/ticket IDs without message bodies or credentials.
- If a later lookup identifies a phone already linked to a different active ticket in that department, preserve both
  tickets, audit `EMAIL_PHONE_LINK_CONFLICT`, and do not silently merge or duplicate the phone link.

## V1.6 Graph setup (still applicable)

**Start here:** pair with Frontend V1.6. Use your existing `.env` and PostgreSQL database; preserve encryption keys and
previous migrations. Back up the database before upgrading. Flyway V12 adds `graph_mail_sync`; V1–V11 remain unchanged.
The single V27 3CX XML is unchanged. No WebSocket or separate service.

See [Microsoft Graph setup](docs/GRAPH-EMAIL-SETUP.md). Select Graph for browser authorization without Exchange
PowerShell. Legacy SMTP/IMAP and other provider options are retained. Graph default redirect:
`http://localhost:8085/api/v1/integrations/microsoft-graph/callback`. Use HTTPS in production. The client secret is
supplied in the Super Admin integration form, not in global application properties. Diagnostic AADSTS error reporting
from the later V1.5 patch is included.

New endpoints: `GET /api/v1/integrations/{id}/graph-setup`, `POST /api/v1/integrations/{id}/graph-authorize` (Super
Admin only), `POST /api/v1/integrations/microsoft-graph/callback` (one-time OAuth state, PKCE, initiating admin session
validation). The existing `POST /api/v1/integrations/{id}/test-email` returns the `graph` check for Graph accounts.

Run on JDK 21: `mvn clean verify`, then `mvn spring-boot:run`. Full builds and live Graph tests are pending. See
VERIFICATION.md.

---

## Previous release notes (historical; V1.6 instructions above take precedence)

# Sophidesk V1.5 — agent performance, ticket history and access

Use Backend and Frontend V1.5 together. V1.5 preserves V1.4 mail provider options and the V27 3CX template. One Java 21
Spring Boot application, PostgreSQL, REST polling. No WebSocket.

## V1.5 upgrade (read first)

1. Back up PostgreSQL, stop the old application, and copy the existing `.env` into the new backend. Retain the original
   database, JWT and encryption keys; handle any compromised credentials separately and safely.
2. Flyway V1–V9 are unchanged. V10 adds immutable handling-user attribution and structured call-end timestamps,
   backfills known historical recipients and sent-message actors, and adds reporting indexes. V11 adds audited ticket
   soft deletion. Older calls without a trustworthy hang-up time do not contribute to response-time KPIs.
3. Run `mvn clean verify` and `mvn spring-boot:run` on JDK 21. Start Frontend V1.5 with `npm install` and
   `npm run build`, then serve `dist` through Nginx for LAN access. Dev server stays localhost-only; use HTTPS for live
   credentials.
4. Do not re-upload the unchanged V27 3CX XML if it already works. Disable the 3CX answer-time contact popup, not
   journaling. Agents must have the correct unique extension and active department membership, and their Sophidesk
   portal must be open.

## Ticket and call rules

- Active tickets are OPEN/IN_PROGRESS; closed/resolved views are CLOSED/RESOLVED. All use server-side pagination and
  filters. Existing active tickets are reused within the department and customer identity; a later communication after
  closure opens a new ticket.
- Every distinct communication has an event and a task/history record. Answered inbound/outbound calls are COMPLETED;
  inbound missed calls are OPEN. An unanswered outbound call to the agent's own customer is also COMPLETED history,
  without implying the call was answered. A&S owner extension is authoritative if available; otherwise a matching
  existing CRM ticket owner is used. A new ticket's automatic assignment alone is not proof of customer ownership. For
  pending classification, a later owner match completes only untouched auto-created unanswered-call tasks, not
  edited/manual follow-ups. Unanswered outbound calls to another or unverified owner remain OPEN. Existing classified
  tickets use stored classification.
- After-call popups are private: recipient user UUID and current extension must both match the stored handler. The
  backend rechecks active membership and access, and the browser also checks the recipient and extension. An unmapped or
  queue-only handler receives no personal popup. Super Admin can view all tickets but does not receive other users'
  popups. Assigned tickets are visible to their eligible owners and task participants; unassigned work remains a
  department queue.
- Super Admin alone may delete a ticket. Deletion is soft (removed from ticket list, inbox, reminders, pipeline and
  reporting; history and receipts are retained). It is blocked while outbound messages are queued/sending, and checks
  the row version. It does not erase individual completed call records or offer restore in this release. A repeated
  delivery of the deleted ticket's old provider event is still deduplicated.
- Completed communication-linked tasks are read-only history. Open tasks and completed/cancelled history can be filtered
  separately.

## Reports

`GET /api/v1/reports/agent-performance?from=2026-12-14&to=2026-12-14&departmentId=<uuid>&agentId=<uuid>` uses inclusive
GST dates, up to 366 days. Requires TICKETS:READ (or Super Admin). Non-admins see their own activity, within accessible
tickets and departments. Admin can filter by agent or department. Date range applies to activity and closure events; the
ticket snapshot is current state.

Response time = inbound answered call hang-up to the first later answered outbound call's start or provider-accepted
outbound message on the same ticket by the same agent, before the next answered inbound call for that ticket and agent.
It is not ringing/answer delay and does not prove that a message was delivered or read. Unanswered outbound attempts
count as follow-up attempts but not successful responses. Follow-up rate = followed-up inbound episodes / trackable
inbound episodes. No data yields null/—, not a fabricated zero response time. Closure counts are audited closure events
(a reopened/reclosed ticket may count again); lead closures are not necessarily lead conversions or won sales. Deleted
tickets are excluded. Historical agent IDs are recorded only where known; old missed or unmapped calls appear under an
unmapped row for admins.

APIs added/extended:

- GET /api/v1/tickets?statusGroup=ACTIVE or FINISHED (omit for all)
- GET /api/v1/tickets/{id}/tasks?statusGroup=ACTIVE or HISTORY (omit for all)
- DELETE /api/v1/tickets/{id}?version=<current-version> (Super Admin)
- GET /api/v1/reports/agent-performance

Live PBX, A&S, email provider tests, full Maven/Vite compilation and database integration remain pending. See
VERIFICATION.md.

## Earlier implementation notes (V1.5 rules above take precedence)

# Sophidesk Backend V1.4 — email provider and OAuth2 release

Full V1.3 source with per-mailbox Gmail, Microsoft 365, Outlook.com and custom SMTP/IMAP support. Use Frontend V1.5. All
existing nine Flyway migrations are unchanged. Preserve your existing `.env`, database and encryption key; merge the
approved hosts into `MAIL_ALLOWED_HOSTS`. See [Email setup](docs/EMAIL-SETUP.md) for exact configuration and
prerequisites. Super Admin can test the saved email account before enabling via
`POST /api/v1/integrations/{id}/test-email`. OAuth credentials are encrypted; delegated OAuth requires an already issued
refresh token (no interactive consent wizard). Full Maven and provider testing remains pending.

## Previous V1.3 reference (V1.4 changes take precedence)

# Sophidesk Backend V1.3 — post-call and A&S routing release

Java 21, Spring Boot 4.1.3, PostgreSQL modular monolith. Use Frontend V1.5. This is a development source release. No
WebSocket, Python runtime or broker.

## Upgrade

1. On a verified clean machine, stop the old backend and back up PostgreSQL. Copy your existing `.env` into this project
   root. Retain the database, JWT secret/issuer and integration encryption key/ID; rotate compromised credentials from a
   clean machine using a reviewed migration plan. Never regenerate the encryption key blindly.
2. Keep the same database; Flyway V1–V8 are byte-for-byte unchanged. V9 adds the A&S owner-extension column, visibility
   indexes, and the `call_followups` table. Do not edit applied migration files.
3. Verify `.env` values, then run `mvn clean verify` and `mvn spring-boot:run`. Use JDK 21. Check
   `curl -i http://127.0.0.1:8085/actuator/health`.
4. For isolated LAN 3CX tests only, configure `SERVER_ADDRESS=0.0.0.0`, `SERVER_PORT=8085`; allow the PBX source IP at
   the firewall. Use HTTPS and exact frontend origins in production. CORS does not control server-to-server access. Keep
   `X-Integration-Key` authentication on.

## Configuration and workflow

- Super Admin > Users: set the real unique 3CX extension for each agent and ensure that the agent belongs to the active
  department configured on the integration. Grant `TICKETS:READ` plus appropriate task/inbox permissions.
- 3CX handles CALL only. WhatsApp sends its provider sender number directly; email sends the sender address to A&S email
  lookup. Facebook/Instagram use provider-scoped identities; never guess phone numbers.
- Super Admin > Integrations > Ali & Sons API: configure the exact supplied phone and email URLs (the paths may be the
  same), request field names, HTTP methods, auth and JSON pointers. Add actual HTTPS API hosts to
  `ALI_SONS_ALLOWED_HOSTS` (existing outbound allowlist policy). No provider URL or response format is assumed.
- Phone lookup accepts E164 or digits-only based on `phoneFormat`. Use e.g. `typePointer=/customerType`,
  `idPointer=/customerId`, `namePointer=/customerName`, `ownerExtensionPointer=/ownerExtension` only if these are the
  fields actually supplied. CLIENT maps to CUSTOMER by default; use `typeMapping` for other raw values. Unknown
  values/API failures are never assumed NOT_REGISTERED. An extension, if supplied, must match the application's 3–8
  digit extension format.
- Email lookup mode PHONE (default): use `emailField` (e.g. email), `emailPhonePointer` and other email endpoint/auth
  settings. The worker resolves a single phone, then routes the event and queues phone classification for a
  new/unclassified ticket. CLASSIFICATION mode: map `emailTypePointer`, optional `emailIdPointer`, `emailNamePointer`,
  `emailOwnerExtensionPointer` and optional `emailPhonePointer`; use the returned classification directly. If configured
  explicit `emailNoMatchPointer` + `emailNoMatchValue` match, create a NOT_REGISTERED ticket even without a phone.
  Missing/ambiguous responses or API failures remain in the durable pending email queue and retry. The existing
  typeMapping applies to both modes.
- A distinct call/message creates one task and activity. New ticket starts OPEN; answered call task is COMPLETED;
  missed/unanswered tasks are OPEN. Existing active ticket in the same department is reused and a new task is added.
  Existing classified tickets retain classification. OPPORTUNITY creates one OPEN opportunity per ticket.
- The actual eligible 3CX handling extension is the first choice for assigning a new/unassigned ticket and its call
  task. A&S owner extension is stored separately and is a fallback for an unassigned active ticket/open tasks. Never
  override an existing owner or actual handling agent. If a different authorized agent handles a later call for the same
  active ticket, they become a participant through their task. Unmapped agents leave a ticket unassigned unless A&S
  resolves an eligible owner.
- Privacy: assigned ticket, activity, inbox, opportunity and reminder access is restricted on the backend to current
  department members who own the ticket or have a non-cancelled assigned task on it. Unassigned tickets are department
  queues. Super Admin can view all. Participating agents may view shared ticket history; unrelated agents cannot.
  Pending email queues are department-scoped before ticket routing.

## After-call notifications

`GET /api/v1/call-followups` returns unread completed-call notifications for the authenticated agent, not the entire
department. `POST /api/v1/call-followups/{eventId}/acknowledge` acknowledges the recipient's own notification
atomically. Both require ticket read access. Records are inserted in the same transaction as the call event/task;
repeated provider events do not generate new notifications. A notification waits for classification, with a 15-second
fallback so A&S downtime cannot suppress the call. Polling every 5 seconds, no WebSocket. Frontend auto-opens on the
focused dashboard or contact screen when safe; elsewhere an Open ticket card avoids discarding edits. The portal must be
open; disable the automatic 3CX answer-time popup on each agent client. Super Admin still sees the ticket list, but does
not receive other agents' post-call notifications.

## 3CX

Upload only `docs/3cx-call-journaling.xml` (SophideskV27). See [3CX-SETUP.md](docs/3CX-SETUP.md). Lookup is a read-only
phone placeholder and never calls A&S or writes a ticket. ReportCall is responsible for journaling after hang-up. This
preserves contact matching without leaking customer names through the unauthenticated-agent PBX lookup. Disable
automatic opening of contact URL in the agent's Web Client.

## Verification

See VERIFICATION.md. This source release is not production-certified. Full Maven compile, database startup/migrations,
access isolation/concurrency tests, provider authentication and live calls remain pending. The real A&S contract has not
been supplied.
