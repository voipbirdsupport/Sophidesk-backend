# Sophidesk V2

**Read [V2-UPGRADE.md](V2-UPGRADE.md) first.** V2 extends the V1.9 Updated source. The retained notes below describe the original features; V2 ownership, filtering and migration rules supersede earlier guidance.

# Sophidesk V1.9 — Ticket assignment notifications and compact workspace

Use Backend and Frontend V1.9 together. Flyway V15 records assignment notifications. The header bell displays unread assigned-ticket notices, with task reminders available inside the panel. See the V1.9 notification guide.

 Preserve the existing database and configuration; Flyway V14 adds Graph email thread history and reply assignment. See [Email conversations and assignment](docs/EMAIL-THREADS.md). The V1.7 customer profiles, V1.6.1 email hotfix, Graph consent and V27 3CX template remain in place. Full live integration tests are still required.

## Previous release documentation

# Sophidesk Backend V1.7 — customer profiles and identity matching

**Current release:** use with Frontend V1.7. Based on Backend V1.6.1, including the independent Graph email import and reply-routing fixes. Back up PostgreSQL, stop the old backend, preserve the existing `.env`, database, encryption key, Graph authorization and cursor. Flyway V13 adds the customer master and unique normalized contact identifiers; V1–V12 are unchanged. Do not reset the existing queue or recreate the database. See [Customer profiles](docs/CUSTOMER-PROFILES.md).

Run JDK 21 `mvn clean verify`, then `mvn spring-boot:run`. Build Frontend V1.7 with `npm install`, `npm test`, `npm run build`; serve built assets with Nginx and HTTPS for live credentials. Vite remains localhost-only. The V27 CRM XML remains unchanged. No WebSockets or extra services.

**Validation:** source parsing and isolated policy tests passed; full dependency-resolved Maven/Vite builds, Flyway execution and end-to-end tests are pending. See VERIFICATION.md.

---
## Historical release notes (V1.7 instructions above take precedence)

# Sophidesk Backend V1.6.1 — email import hotfix

**Upgrade:** Pair with existing Frontend V1.6. Stop V1.6, back up PostgreSQL and preserve your local `.env`, database settings and encryption key. No new Flyway migration or Microsoft authorization is required. Existing queued mail is retried by the worker; do not reset Graph cursors or modify queue statuses.

- Import mail into tickets without requiring A&S. A healthy configured lookup still resolves identity before routing; missing, failing or malformed lookup falls back to email-only ingestion.
- Pending email classification uses existing `classification_jobs` and retries when A&S email lookup is configured. No-match is not assumed.
- Graph-origin messages are eligible for replies, subject to existing account and access checks.
- Email import and Graph staging log counts/ticket IDs without message bodies or credentials.
- If a later lookup identifies a phone already linked to a different active ticket in that department, preserve both tickets, audit `EMAIL_PHONE_LINK_CONFLICT`, and do not silently merge or duplicate the phone link.

## V1.6 Graph setup (still applicable)

**Start here:** pair with Frontend V1.6. Use your existing `.env` and PostgreSQL database; preserve encryption keys and previous migrations. Back up the database before upgrading. Flyway V12 adds `graph_mail_sync`; V1–V11 remain unchanged. The single V27 3CX XML is unchanged. No WebSocket or separate service.

See [Microsoft Graph setup](docs/GRAPH-EMAIL-SETUP.md). Select Graph for browser authorization without Exchange PowerShell. Legacy SMTP/IMAP and other provider options are retained. Graph default redirect: `http://localhost:8085/api/v1/integrations/microsoft-graph/callback`. Use HTTPS in production. The client secret is supplied in the Super Admin integration form, not in global application properties. Diagnostic AADSTS error reporting from the later V1.5 patch is included.

New endpoints: `GET /api/v1/integrations/{id}/graph-setup`, `POST /api/v1/integrations/{id}/graph-authorize` (Super Admin only), `POST /api/v1/integrations/microsoft-graph/callback` (one-time OAuth state, PKCE, initiating admin session validation). The existing `POST /api/v1/integrations/{id}/test-email` returns the `graph` check for Graph accounts.

Run on JDK 21: `mvn clean verify`, then `mvn spring-boot:run`. Full builds and live Graph tests are pending. See VERIFICATION.md.

---
## Previous release notes (historical; V1.6 instructions above take precedence)

# Sophidesk V1.5 — agent performance, ticket history and access

Use Backend and Frontend V1.5 together. V1.5 preserves V1.4 mail provider options and the V27 3CX template. One Java 21 Spring Boot application, PostgreSQL, REST polling. No WebSocket.

## V1.5 upgrade (read first)

1. Back up PostgreSQL, stop the old application, and copy the existing `.env` into the new backend. Retain the original database, JWT and encryption keys; handle any compromised credentials separately and safely.
2. Flyway V1–V9 are unchanged. V10 adds immutable handling-user attribution and structured call-end timestamps, backfills known historical recipients and sent-message actors, and adds reporting indexes. V11 adds audited ticket soft deletion. Older calls without a trustworthy hang-up time do not contribute to response-time KPIs.
3. Run `mvn clean verify` and `mvn spring-boot:run` on JDK 21. Start Frontend V1.5 with `npm install` and `npm run build`, then serve `dist` through Nginx for LAN access. Dev server stays localhost-only; use HTTPS for live credentials.
4. Do not re-upload the unchanged V27 3CX XML if it already works. Disable the 3CX answer-time contact popup, not journaling. Agents must have the correct unique extension and active department membership, and their Sophidesk portal must be open.

## Ticket and call rules

- Active tickets are OPEN/IN_PROGRESS; closed/resolved views are CLOSED/RESOLVED. All use server-side pagination and filters. Existing active tickets are reused within the department and customer identity; a later communication after closure opens a new ticket.
- Every distinct communication has an event and a task/history record. Answered inbound/outbound calls are COMPLETED; inbound missed calls are OPEN. An unanswered outbound call to the agent's own customer is also COMPLETED history, without implying the call was answered. A&S owner extension is authoritative if available; otherwise a matching existing CRM ticket owner is used. A new ticket's automatic assignment alone is not proof of customer ownership. For pending classification, a later owner match completes only untouched auto-created unanswered-call tasks, not edited/manual follow-ups. Unanswered outbound calls to another or unverified owner remain OPEN. Existing classified tickets use stored classification.
- After-call popups are private: recipient user UUID and current extension must both match the stored handler. The backend rechecks active membership and access, and the browser also checks the recipient and extension. An unmapped or queue-only handler receives no personal popup. Super Admin can view all tickets but does not receive other users' popups. Assigned tickets are visible to their eligible owners and task participants; unassigned work remains a department queue.
- Super Admin alone may delete a ticket. Deletion is soft (removed from ticket list, inbox, reminders, pipeline and reporting; history and receipts are retained). It is blocked while outbound messages are queued/sending, and checks the row version. It does not erase individual completed call records or offer restore in this release. A repeated delivery of the deleted ticket's old provider event is still deduplicated.
- Completed communication-linked tasks are read-only history. Open tasks and completed/cancelled history can be filtered separately.

## Reports

`GET /api/v1/reports/agent-performance?from=2026-12-14&to=2026-12-14&departmentId=<uuid>&agentId=<uuid>` uses inclusive GST dates, up to 366 days. Requires TICKETS:READ (or Super Admin). Non-admins see their own activity, within accessible tickets and departments. Admin can filter by agent or department. Date range applies to activity and closure events; the ticket snapshot is current state.

Response time = inbound answered call hang-up to the first later answered outbound call's start or provider-accepted outbound message on the same ticket by the same agent, before the next answered inbound call for that ticket and agent. It is not ringing/answer delay and does not prove that a message was delivered or read. Unanswered outbound attempts count as follow-up attempts but not successful responses. Follow-up rate = followed-up inbound episodes / trackable inbound episodes. No data yields null/—, not a fabricated zero response time. Closure counts are audited closure events (a reopened/reclosed ticket may count again); lead closures are not necessarily lead conversions or won sales. Deleted tickets are excluded. Historical agent IDs are recorded only where known; old missed or unmapped calls appear under an unmapped row for admins.

APIs added/extended:
- GET /api/v1/tickets?statusGroup=ACTIVE or FINISHED (omit for all)
- GET /api/v1/tickets/{id}/tasks?statusGroup=ACTIVE or HISTORY (omit for all)
- DELETE /api/v1/tickets/{id}?version=<current-version> (Super Admin)
- GET /api/v1/reports/agent-performance

Live PBX, A&S, email provider tests, full Maven/Vite compilation and database integration remain pending. See VERIFICATION.md.

## Earlier implementation notes (V1.5 rules above take precedence)

# Sophidesk Backend V1.4 — email provider and OAuth2 release

Full V1.3 source with per-mailbox Gmail, Microsoft 365, Outlook.com and custom SMTP/IMAP support. Use Frontend V1.5. All existing nine Flyway migrations are unchanged. Preserve your existing `.env`, database and encryption key; merge the approved hosts into `MAIL_ALLOWED_HOSTS`. See [Email setup](docs/EMAIL-SETUP.md) for exact configuration and prerequisites. Super Admin can test the saved email account before enabling via `POST /api/v1/integrations/{id}/test-email`. OAuth credentials are encrypted; delegated OAuth requires an already issued refresh token (no interactive consent wizard). Full Maven and provider testing remains pending.

## Previous V1.3 reference (V1.4 changes take precedence)

# Sophidesk Backend V1.3 — post-call and A&S routing release

Java 21, Spring Boot 4.1.3, PostgreSQL modular monolith. Use Frontend V1.5. This is a development source release. No WebSocket, Python runtime or broker.

## Upgrade

1. On a verified clean machine, stop the old backend and back up PostgreSQL. Copy your existing `.env` into this project root. Retain the database, JWT secret/issuer and integration encryption key/ID; rotate compromised credentials from a clean machine using a reviewed migration plan. Never regenerate the encryption key blindly.
2. Keep the same database; Flyway V1–V8 are byte-for-byte unchanged. V9 adds the A&S owner-extension column, visibility indexes, and the `call_followups` table. Do not edit applied migration files.
3. Verify `.env` values, then run `mvn clean verify` and `mvn spring-boot:run`. Use JDK 21. Check `curl -i http://127.0.0.1:8085/actuator/health`.
4. For isolated LAN 3CX tests only, configure `SERVER_ADDRESS=0.0.0.0`, `SERVER_PORT=8085`; allow the PBX source IP at the firewall. Use HTTPS and exact frontend origins in production. CORS does not control server-to-server access. Keep `X-Integration-Key` authentication on.

## Configuration and workflow

- Super Admin > Users: set the real unique 3CX extension for each agent and ensure that the agent belongs to the active department configured on the integration. Grant `TICKETS:READ` plus appropriate task/inbox permissions.
- 3CX handles CALL only. WhatsApp sends its provider sender number directly; email sends the sender address to A&S email lookup. Facebook/Instagram use provider-scoped identities; never guess phone numbers.
- Super Admin > Integrations > Ali & Sons API: configure the exact supplied phone and email URLs (the paths may be the same), request field names, HTTP methods, auth and JSON pointers. Add actual HTTPS API hosts to `ALI_SONS_ALLOWED_HOSTS` (existing outbound allowlist policy). No provider URL or response format is assumed.
- Phone lookup accepts E164 or digits-only based on `phoneFormat`. Use e.g. `typePointer=/customerType`, `idPointer=/customerId`, `namePointer=/customerName`, `ownerExtensionPointer=/ownerExtension` only if these are the fields actually supplied. CLIENT maps to CUSTOMER by default; use `typeMapping` for other raw values. Unknown values/API failures are never assumed NOT_REGISTERED. An extension, if supplied, must match the application's 3–8 digit extension format.
- Email lookup mode PHONE (default): use `emailField` (e.g. email), `emailPhonePointer` and other email endpoint/auth settings. The worker resolves a single phone, then routes the event and queues phone classification for a new/unclassified ticket. CLASSIFICATION mode: map `emailTypePointer`, optional `emailIdPointer`, `emailNamePointer`, `emailOwnerExtensionPointer` and optional `emailPhonePointer`; use the returned classification directly. If configured explicit `emailNoMatchPointer` + `emailNoMatchValue` match, create a NOT_REGISTERED ticket even without a phone. Missing/ambiguous responses or API failures remain in the durable pending email queue and retry. The existing typeMapping applies to both modes.
- A distinct call/message creates one task and activity. New ticket starts OPEN; answered call task is COMPLETED; missed/unanswered tasks are OPEN. Existing active ticket in the same department is reused and a new task is added. Existing classified tickets retain classification. OPPORTUNITY creates one OPEN opportunity per ticket.
- The actual eligible 3CX handling extension is the first choice for assigning a new/unassigned ticket and its call task. A&S owner extension is stored separately and is a fallback for an unassigned active ticket/open tasks. Never override an existing owner or actual handling agent. If a different authorized agent handles a later call for the same active ticket, they become a participant through their task. Unmapped agents leave a ticket unassigned unless A&S resolves an eligible owner.
- Privacy: assigned ticket, activity, inbox, opportunity and reminder access is restricted on the backend to current department members who own the ticket or have a non-cancelled assigned task on it. Unassigned tickets are department queues. Super Admin can view all. Participating agents may view shared ticket history; unrelated agents cannot. Pending email queues are department-scoped before ticket routing.

## After-call notifications

`GET /api/v1/call-followups` returns unread completed-call notifications for the authenticated agent, not the entire department. `POST /api/v1/call-followups/{eventId}/acknowledge` acknowledges the recipient's own notification atomically. Both require ticket read access. Records are inserted in the same transaction as the call event/task; repeated provider events do not generate new notifications. A notification waits for classification, with a 15-second fallback so A&S downtime cannot suppress the call. Polling every 5 seconds, no WebSocket. Frontend auto-opens on the focused dashboard or contact screen when safe; elsewhere an Open ticket card avoids discarding edits. The portal must be open; disable the automatic 3CX answer-time popup on each agent client. Super Admin still sees the ticket list, but does not receive other agents' post-call notifications.

## 3CX

Upload only `docs/3cx-call-journaling.xml` (SophideskV27). See [3CX-SETUP.md](docs/3CX-SETUP.md). Lookup is a read-only phone placeholder and never calls A&S or writes a ticket. ReportCall is responsible for journaling after hang-up. This preserves contact matching without leaking customer names through the unauthenticated-agent PBX lookup. Disable automatic opening of contact URL in the agent's Web Client.

## Verification

See VERIFICATION.md. This source release is not production-certified. Full Maven compile, database startup/migrations, access isolation/concurrency tests, provider authentication and live calls remain pending. The real A&S contract has not been supplied.

---

# Previous module/API reference (V1.3 changes above take precedence)

# Sophidesk - Java backend (Phase 6, V1.3 development release)

Java 21 / Spring Boot 4.1.3 / PostgreSQL 15+ / JJWT 0.13.0.

## Source and channel boundaries

This is a standard Maven Java 21 Spring Boot source tree. Use the Java, XML, SQL and properties files directly; no Python installer is required.

- 3CX handles telephone calls only. The single V27 CRM template performs a local read-only phone match and invokes ReportCall after call end; only journal processing may call A&S. No WhatsApp, email or social event is routed through the PBX.
- WhatsApp receives Meta Cloud API messages directly. The sender phone is taken from the provider event when available, not from the PBX or the configured business number.
- Email receives messages directly from a configured IMAP mailbox. The message is durably staged, then the Ali & Sons email lookup resolves its phone before ticket routing.
- Facebook Messenger and Instagram receive native Meta webhooks. Store provider-scoped sender identifiers, not guessed phone numbers. Other social providers require their own adapter or an explicitly trusted relay.
- Each enabled integration has its own department routing and credentials, managed by the system administrator. Multiple accounts may be configured. Disable or change one integration without requiring 3CX to be active.
- Every distinct inbound message or journaled call creates one communication event and one task. Reuse the latest OPEN/IN_PROGRESS ticket for the same normalized phone in the same department; if the phone is unavailable, match the email or the integration-scoped social identity. Resolved/closed tickets are not reopened automatically. New tickets with a valid phone enqueue classification; existing classified tickets retain their classification and opportunity. Never infer a phone from a numeric social sender ID.
- Classification and sales pipeline are shared across all channels. Only OPPORTUNITY creates an OPEN opportunity. Provider failures remain pending/retryable or failed, never NOT_REGISTERED by inference.

This is a review source tree, not a verified production release. Full Maven compilation, PostgreSQL startup and live provider verification remain acceptance gates. Plain-text outbound replies and the inbox API are implemented in Phase 5. Attachments and automatic social identity linking remain pending.

## Database and local configuration

Use a disposable PostgreSQL instance for verification. In psql, as the database administrator:

```sql
CREATE ROLE omnicrm_app LOGIN;
\password omnicrm_app
CREATE DATABASE omnicrm OWNER omnicrm_app;
```

Install JDK 21, Maven 3.9+, and PostgreSQL. In the project directory:

```
cp .env.example .env
chmod 600 .env
openssl rand -base64 64 | tr -d '\n'; echo
openssl rand -base64 32 | tr -d '\n'; echo
```

Use the first random output as JWT_SECRET and the second as INTEGRATION_ENCRYPTION_KEY. Set the database password, bootstrap admin email and a strong admin password. Quote values appropriately for your shell; do not commit .env or send secrets in chat. Keep the encryption key in a secret manager and back it up separately from the database. The cipher tags a key version but does not yet implement multi-key rotation.

```
set -a
. ./.env
set +a
mvn clean verify
mvn spring-boot:run
```

Server binds to 127.0.0.1:8085 by default. For a live installation, use a TLS reverse proxy with a trusted certificate, request size/rate limits, and a restricted firewall. Configure CORS_ORIGINS to exact frontend origins. Do not put credentials in logs, access URLs or frontend source. Bootstrap password is only used if no system administrator exists; after successful creation remove it from the deployment environment. The sample application enables only health/info actuator endpoints (info is authenticated).

User passwords are BCrypt hashes; JWT uses HS512 with a separate secret; refresh tokens and relay keys use SHA-256 hashes; provider credentials that must be retrieved are encrypted using AES-256-GCM. Login throttling uses PostgreSQL; Redis and WebSocket are planned, not configured. At the reverse proxy apply per-client limits because the app intentionally does not trust arbitrary forwarded-IP headers. Browser refresh tokens should be managed through a secure BFF or another reviewed storage design; do not persist them in localStorage by default.

## Phase 1: identity and security

- `/api/v1/auth/login`, `/refresh`, `/logout`, `/change-password`, `/me`
- `/api/v1/users`, `/roles`, `/modules`, `/departments`: POST, GET, GET by UUID, PUT by UUID, DELETE by UUID.
- `/api/v1/users/{id}/reset-password`: POST.
- `/api/v1/departments/{id}/users/{userId}`: PUT to add, DELETE to remove; `/departments/{id}/users` lists members.
- `/api/v1/audit`: paginated GET.
- Pagination uses zero-based `page`, `size` 1-100. Updates require the current `version` from the GET response. Users are soft-deleted; unused roles/modules/departments can be hard-deleted. Built-in modules and the bootstrap system administrator are protected. Identity-management mutations are root-only to prevent role escalation; read grants are dynamic. Operational roles and departmental memberships are not seeded. Module permissions are evaluated from the database each authenticated request.

Example role payload (replace the module UUID from GET /modules):

```json
{"code":"SALES_AGENT","name":"Sales Agent","description":"Sales operations","grants":[{"moduleId":"00000000-0000-0000-0000-000000000000","read":true,"create":true,"update":true,"delete":false}]}
```

## Phase 2: tickets, tasks, pipeline and classification queue

- `POST /api/v1/tickets` manual communication event ingestion, with client-generated event UUID for idempotency. A separate ticket UUID is generated by the server.
- `GET /api/v1/tickets/{id}`, `GET /api/v1/tickets`, `PUT /api/v1/tickets/{id}`.
- `GET /api/v1/tickets/{id}/events`: paginated communication history.
- `PATCH /api/v1/tickets/{id}/phone`: attach a phone to an unidentified email/social event.
- `/api/v1/tickets/{id}/tasks`: POST, GET, GET by task UUID, PUT and DELETE (cancel).
- `/api/v1/sales-pipeline`: GET, GET by UUID, PUT by UUID.
- `POST /api/v1/tickets/{id}/classification/retry`: root-only retry of a failed lookup job.

Every distinct incoming event creates one activity and one task, under an existing active ticket if available, otherwise under a new UUID. Answered calls create COMPLETED tasks; missed/unanswered calls and inbound messages create OPEN tasks. Integration-scoped receipts prevent repeated deliveries from generating duplicate tasks. V5 adds per-event channel and task linkage and serializes routing within each department using a database row lock. Legacy duplicate active tickets are not merged automatically: the latest matching ticket is selected. The sales pipeline retains one opportunity per ticket. An existing classified ticket is not automatically reclassified on each message; a later reclassification workflow remains a separate enhancement.

`AliSonsClient` is a port with a configurable HTTP implementation (`HttpAliSonsClient`). Without an enabled approved configuration, jobs remain pending and no external calls are attempted. The worker claims jobs using PostgreSQL SKIP LOCKED, uses lease fencing and exponential retry, and commits the classification and opportunity together. The actual API contract, response mappings, authentication, allowed hosts and live behavior still require verification. A missing phone is AWAITING_PHONE, and provider errors are never converted to NOT_REGISTERED. The supported classes are CUSTOMER, LEAD, PROSPECT, OPPORTUNITY, NOT_REGISTERED and NONRMN. Confirm the provider's exact spelling and mapping separately.

## Phase 3: integration settings and receiver APIs

`/api/v1/integrations`: root-only CRUD and POST `/{id}/rotate-webhook-key`. The admin selects provider, department, public settings, and credentials. Configurations start inactive; credentials are write-only and encrypted. A newly generated webhook key is returned once; only its hash is stored. The key is rotated if lost. Routing department is immutable after creation; disable and create another configuration to reroute. The deletion operation disables, erases credentials and invalidates the key, while preserving the identity.

Provider configuration types: THREE_CX, WHATSAPP_CLOUD, EMAIL_SMTP_IMAP, FACEBOOK_MESSENGER, INSTAGRAM, GENERIC_SOCIAL, ALI_SONS. These are proposed providers; verify the actual customer choices. Native inbound Meta and IMAP adapters and a configurable Ali & Sons HTTP client are present in source, not live verified. Do not enter secrets into public settings. Configure approved destination hosts, account identifiers and provider credentials. Generic social currently uses a trusted relay; it is not a native provider adapter.

`POST /api/v1/webhooks/3cx/{integrationId}/calls` accepts `X-Integration-Key` (not a user's JWT), e.g.:

```json
{"callType":"Missed","number":"0501234567","agent":"100","queueExtension":"800","startTimeMillis":1797235200000,"endTimeMillis":1797235220000,"duration":"00:00:00"}
```

External PBX calls with Inbound, Outbound, Missed, Notanswered (and Unanswered) are mapped to the four journal types. A stable upstream `externalCallId` is preferred when available. 3CX ReportCall does not document one, so the receiver derives a fingerprint from call type, external number, agent, queue, start/end milliseconds and duration when none is supplied. This is best-effort deduplication and may not distinguish all call legs. Test on the target PBX. The single V27 XML in `docs/3cx-call-journaling.xml` includes read-only contact lookup and ReportCall. It accepts HTTP or HTTPS Sophidesk origins and needs live PBX testing. Validate matched and unmatched calls, screen pop, and the installed PBX version. The request uses a header rather than a URL-path secret.

`POST /api/v1/webhooks/relay/{integrationId}/messages` accepts normalized inbound events from a trusted relay, authenticated with its integration key. Channel and department are determined from the integration configuration, not the payload. It is not a native provider webhook; direct Meta calls use `GET` and `POST /api/v1/webhooks/meta/{integrationId}` for verification and authenticated native events. IMAP synchronization runs internally and requires no webhook or PBX.

## Smoke verification (disposable DB only)

Run `mvn clean verify` and start the application against a disposable PostgreSQL database. Verify CRUD, authentication, department isolation, ticket creation and deduplication, provider authentication, missing-phone handling, and classification transitions. Test each provider independently with 3CX disabled for non-call channels. Do not use production accounts or data for smoke tests.

## Remaining acceptance gates

1. Compile all Java dependencies with Maven and run unit tests. Validate Flyway migrations and Hibernate schema validation on PostgreSQL.
2. Run the smoke test and add transaction/concurrency, access-control, webhook replay, classification-worker, and security integration tests against real PostgreSQL.
3. Obtain actual Ali & Sons lookup URL, request and response samples for all six outcomes, auth method, rate limits, and allowed hosts. Configure and test `HttpAliSonsClient` against the actual contract without borrowing the Y-Axis Salesforce contract.
4. Test the 3CX XML on the target PBX (all four outcomes, unknown number, transfer, queue, and repeat); verify contact lookup and screen pop; design authenticated recording access where required. Consider CDR identifier reconciliation if a strict one-ticket-per-call guarantee is necessary.
5. Test the native WhatsApp/Meta and selected social receivers, account routing, IMAP UID synchronization, retry/idempotency and delivery statuses. Verify outbound replies and supported provider authentication modes; implement attachment handling.
6. Finalize department routing policy, ticket grouping, SLAs, password-recovery/MFA policy, external secret rotation, audit detail/retention, WebSocket notifications, and edge rate limiting. Perform load and security tests and backup/restore validation before production.

## Phase 4: active ticket reuse and A&S email-to-phone lookup

Apply Flyway V5 and V6 after the earlier migrations. No Python runtime is required. Native IMAP stores a durable email identity job before advancing the mailbox UID. The scheduled worker first calls the email lookup; after identity resolution it creates/reuses the ticket and creates its activity and task in the same transaction as marking the job successful. A provider outage, disabled email lookup, or malformed/ambiguous result leaves the message queued. An explicitly configured no-match response allows an email-only ticket. The number lookup/classification runs asynchronously for a newly identified ticket. The native IMAP path is covered by this stage; generic relay and manual ticket creation must provide a resolved phone if they require cross-channel matching.

Configure the existing ALI_SONS integration with `emailLookupPath`, `emailHttpMethod` (GET or POST), `emailField`, `emailPhonePointer` (JSON pointer to one scalar number), optional `emailBaseUrl`, and optional paired `emailNoMatchPointer` / `emailNoMatchValue` for an explicit provider no-match marker. If the email API requires different authentication, use `emailAuthType` (NONE, BEARER, BASIC, API_KEY), `emailApiKeyHeader` and the matching encrypted credential fields (`emailAccessToken`, `emailApiKey`, `emailUsername`, `emailPassword`). The email API host must be in the operator-configured Ali & Sons host allowlist. No actual endpoint or response format is assumed. Do not configure a pointer to the first item of a multi-result array without an agreed selection policy. An email sender match is an internal routing hint, not authentication of the sender.

A successful new activity returns `ticketId`, `created` (new ticket), `taskCreated`, `eventId`, and `taskId`. A duplicate returns `created=false` and `taskCreated=false`, with the same original IDs when available. Historical receipts migrated from V2 preserve the ticket ID but may have null event/task IDs. Pending email jobs can be inspected by an authorized database operator using `SELECT status,count(*) FROM email_identity_jobs GROUP BY status;`; a dashboard/administrative resolution endpoint for ambiguous results remains to be implemented.

Required acceptance tests with real PostgreSQL: first call creates one ticket and task; next call and WhatsApp from same E.164 number create two more tasks under that ticket; replay creates none; same phone in another department creates a separate ticket; a closed ticket causes new UUID; simultaneous first events produce one ticket; email lookup resolves to existing phone ticket; A&S outage retains queued email; confirmed no-match creates/reuses an email-only ticket. Verify migrations against a copy of existing data. Source syntax has been checked but Maven compilation and these integration tests have not been run in this environment.

## Phase 5: Super Admin account activation, unified inbox, and outbound text replies

This remains one Java 21 Spring Boot monolith. Apply V7 through Flyway after V6. The `INBOX` system module is created automatically. Grant agents `INBOX:READ` and `TICKETS:READ`; additionally grant `INBOX:CREATE` to send replies. Integration settings remain Super Admin only. Each active integration has one fixed department; configure additional accounts as separate integrations. Activate using the existing integration update endpoint. The backend validates required account IDs, API version, encrypted credentials, and SMTP/IMAP TLS settings. It rejects another active configuration for the same provider account. Activation checks the structure, not the validity of real access tokens or passwords.

### Configure business accounts

1. Create the department and role grants. `POST /api/v1/integrations` creates an inactive configuration. Submit `provider`, `name`, `departmentId`, `settings`, and `credentials` (write-only). Update via `PUT /api/v1/integrations/{id}` with `active:true`, current `version`, complete public settings, optional replacement credentials and `removeCredentials:[]`. Do not paste live secrets into documentation or logs.
2. WhatsApp: `WHATSAPP_CLOUD`, settings `phoneNumberId`, `businessAccountId`, `appId`, `apiVersion`; encrypted `accessToken`, `appSecret`, `verifyToken`. Configure the Meta business account and subscribe to the messages webhook. Use the application's HTTPS `/api/v1/webhooks/meta/{integrationId}` URL and the chosen verification token in Meta. For multiple accounts within a Meta app, one callback anchor can route signed events to matching enabled accounts.
3. Facebook: `FACEBOOK_MESSENGER`, settings `pageId`, `appId`, `apiVersion`; encrypted `accessToken`, `appSecret`, `verifyToken`. Complete Meta app review/permissions and Page message subscriptions as applicable.
4. Instagram: `INSTAGRAM`, settings `accountId`, `appId`, `apiVersion`, `loginMode` (`INSTAGRAM_LOGIN` or `FACEBOOK_LOGIN`), optional `pageId`; encrypted `accessToken`, `appSecret`, `verifyToken`. Use the matching professional account login flow and permissions. Both login modes need live verification with the corresponding webhook account identifiers and Send API.
5. Email: `EMAIL_SMTP_IMAP`, settings `mailbox`, `username`, `smtpHost`, `smtpPort`, `smtpTlsMode`, `imapHost`, `imapPort`, `imapTlsMode`, `initialImport` (`NEW_ONLY` or `ALL`), optional `folder`. Encrypted `password`, or separate `smtpPassword` and `imapPassword`. SMTP accepts 465/TLS or 587/STARTTLS; IMAP accepts 993/TLS or 143/STARTTLS. Add approved mail hosts to `MAIL_ALLOWED_HOSTS` in deployment configuration. Password/app-password SMTP/IMAP is implemented only where permitted by the provider. V1.4 implements OAuth2 application credentials and delegated refresh tokens; see docs/EMAIL-SETUP.md.
6. Ali & Sons lookup configuration is global and separate from all channels. 3CX is telephone only; all other providers connect directly to the monolith.

### Inbox endpoints (JWT required)

- `GET /api/v1/inbox?channel=WHATSAPP&status=OPEN&search=customer&page=0&size=25`: one row per ticket with latest activity, customer identity and open task count. Channel filter matches any event on that ticket, not only the original channel.
- `GET /api/v1/tickets/{ticketId}/events`: paginated activity history including accepted outbound replies.
- `GET /api/v1/inbox/tickets/{ticketId}/reply-targets`: latest native inbound message per account/recipient (up to 100), including reply window indicator. Queue and worker revalidate the account and permission. No provider credentials exposed.
- `POST /api/v1/inbox/tickets/{ticketId}/replies`: body contains `requestId` (client-generated UUID, stable across a repeated HTTP request), `inboundEventId` (from reply targets), `body` (plain text). Returns 202 with QUEUED, or the same existing queue record for an identical replay by the same requester. No arbitrary recipient field is accepted.
- `GET /api/v1/inbox/tickets/{ticketId}/outbound` and `GET /api/v1/inbox/tickets/{ticketId}/outbound/{id}`: inspect queued, accepted, failed, and uncertain replies; WhatsApp delivery status is projected from its signed status webhooks.
- `GET /api/v1/inbox/pending-emails`: department-scoped metadata for emails waiting on A&S identity resolution. Pending emails cannot yet be replied to from CRM until associated with a ticket.

Reply request example (replace both UUIDs with actual values):

```json
{"requestId":"9c5ee183-a983-42c7-b990-ad073f7d15a6","inboundEventId":"813e1c4f-0e18-4e1e-9d3c-ab597fbda33b","body":"Thank you for contacting us. We will assist you shortly."}
```

The SQL queue has `QUEUED`, `SENDING`, `SENT`, `FAILED`, `UNKNOWN` states. `SENT` means provider/SMTP acceptance, not delivery/read. Accepted replies create a communication event and a completed task on the original ticket in one database transaction. Existing open tasks remain open until explicitly completed. The worker claims jobs with SKIP LOCKED, rechecks account, current user access, ticket state and the standard reply window before send. There is a 60-request/minute per-user enqueue limit. Duplicate request UUIDs do not send again; uncertain outcomes and expired send leases are not replayed automatically. Reconcile UNKNOWN against the provider before explicitly sending another message. This is conservative at-most-one application dispatch per queue entry, not a guarantee of exactly-once provider delivery. A config change or permission revocation after preflight cannot undo an already-started network request.

Meta text replies are restricted to a conservative 24-hour window following a native inbound event (provider-specific extensions and approved templates are not supported yet). The Meta API can impose additional restrictions or reject sends. Email replies use the original inbound subject when available, plus a validated Message-ID for In-Reply-To/References on newly imported mail. Old imports without Message-ID retain subject-only replies. Full RFC reference chains, forwarding, media send/download, provider-side reconciliation and frontend UI remain future work. No 3CX outbound call origination is introduced by this phase.

### Phase 5 verification checklist

Run `mvn clean verify` and validate all migrations on a disposable PostgreSQL database first. Test: Super Admin creates disabled config, incomplete activation is refused, two distinct accounts work, duplicate account activation is refused, agent cannot view integration credentials, department A cannot see or reply to department B ticket, INBOX read-only cannot send, client-supplied arbitrary recipient is ignored/not accepted as routing, same request UUID cannot create two sends, altered same UUID returns conflict, disabled integration or expired messaging window blocks dispatch, uncertain result stays UNKNOWN without automatic replay, provider acceptance creates one event and one completed task on original ticket, WhatsApp status does not generate a new ticket, email replies include the original subject and safe parent Message-ID. Confirm live provider credentials, webhook routing and actual message receipt on authorized test accounts only. Java source syntax and an isolated email Message-ID utility check are verified; full Maven/JUnit, PostgreSQL and provider tests were not run here.

## Phase 6: Ticket priorities, task reminders, and department-based assignment

Apply V8 through Flyway after V7. This phase is limited to these three features: no SLA policies, escalation engine, WebSocket, email/push notifications, or new service deployment. All APIs use the existing JWT and module/department permission model.

### Priorities

Existing priorities remain `LOW`, `NORMAL` (default for newly ingested tickets), `HIGH`, `URGENT`. They are independent of ticket status and customer classification. Change only the priority using `PATCH /api/v1/tickets/{id}/priority` with the current ticket version:

```json
{"priority":"HIGH","version":0}
```

Ticket list supports optional `priority`, `status`, `departmentId`, `assignedUserId`, `unassigned=true`, and `priorityFirst=true`. `priorityFirst=true` sorts URGENT, HIGH, NORMAL, LOW, then newest ticket and ID. Without that flag, existing newest-first ordering remains. A caller cannot filter by a department outside their access. Do not use `unassigned=true` together with `assignedUserId`.

### Assignment

- Integration department is the initial routing boundary. New call tickets get the mapped active 3CX agent as ticket owner when that user belongs to the department. The call task gets that agent; new open communication tasks without a valid call agent inherit the active ticket owner when eligible. Otherwise, tasks remain in the department queue. Completed historical call tasks never inherit an unrelated fallback owner.
- `GET /api/v1/tickets/assignment-options?departmentId={uuid}&page=0&size=25` returns only active members' IDs, display names and extensions. Requires TICKETS:UPDATE or Super Admin; access to the department is required. Agents also need the applicable TICKETS/TASKS grants to view and work on records.
- `PATCH /api/v1/tickets/{id}/assignment` uses the body below. `assignedUserId:null` means leave the ticket unassigned in the selected department. Only active tickets can use this endpoint. Authorized agents can assign within their ticket department; only Super Admin may change departments. Ticket owner changes within the same department do not overwrite existing task assignees. Individual tasks remain assignable through their existing PUT endpoint.

```json
{"departmentId":"11111111-1111-4111-8111-111111111111","assignedUserId":"22222222-2222-4222-8222-222222222222","version":0}
```

A department transfer keeps the ticket UUID and its entire activity history. Open/in-progress tasks move with the ticket and receive the selected destination assignee (or become unassigned); reminder acknowledgments reset. Open sales opportunity owner is cleared for reassignment using the sales pipeline API. Completed/cancelled tasks and final sales stages retain their historical assignee/owner. Transfer is refused if the destination already contains a matching active ticket or the source has QUEUED/SENDING replies. Original-channel reply routes remain usable only when the linked account belongs to the current department. Future inbound events continue to route according to their integration department, not a previous ticket transfer; a new ticket may therefore open in the original department. No automatic cross-department customer merge is performed.

The source/destination department locks serialize transfer with ingest. Ticket/task mutation and reply enqueue lock the parent ticket; assignee validation locks the user. Removing a user from a department, disabling or deleting a user is rejected if they still own active work on an active ticket in the affected scope. Reassign/complete that work first. V8 clears invalid inherited active assignments. No round-robin or workload-balancing algorithm is included.

### Task reminders

The existing task create and full update DTOs now accept optional `remindAt` in addition to `dueAt`. Dates are ISO-8601 instants; the database stores timestamptz. A reminder can be set without a due date; if both are provided, `remindAt` cannot be later than `dueAt`. If `remindAt` is absent, the due date itself is the effective reminder time. If both are absent, no reminder exists. Full PUT must include the desired reminder value, or null to use the due date. For example, Dubai 15:00 and 15:30 are represented by the following UTC instants:

```json
{"title":"Follow up with customer","description":"Confirm appointment","assignedUserId":"22222222-2222-4222-8222-222222222222","dueAt":"2027-01-05T11:30:00Z","remindAt":"2027-01-05T11:00:00Z"}
```

- `GET /api/v1/task-reminders?dueOnly=true&page=0&size=25`: due, unacknowledged reminders on active tickets/tasks; requires TICKETS:READ and TASKS:READ or Super Admin. `dueOnly=false` includes upcoming reminders. Normal users see only their own assigned reminders and unassigned reminders in accessible departments; Super Admin sees all active departments. Reminders include priority, effective reminder time, overdue flag, task/ticket ID and task version.
- `PATCH /api/v1/tickets/{ticketId}/tasks/{taskId}/reminder/acknowledge` with `{"version":0}` acknowledges a due reminder without completing the task. Requires task update access and ownership of the reminder, an unassigned department task, or Super Admin. Acknowledgment for an unassigned task applies to the shared department queue. Acknowledged reminders are hidden; completing/cancelling tasks or resolving/closing tickets hides reminders. Changing schedule/assignee or reopening a completed/cancelled task resets acknowledgment. Task update uses optimistic version checks and the parent ticket lock.
- The list is calculated from durable PostgreSQL timestamps, so due reminders remain available across restarts and while the application is offline. A future frontend can poll this endpoint (for example every 30 seconds while open) to render alerts. No background notification sender, desktop push, SMS or email is implemented here. Automatically created communication tasks have no deadline until an agent sets one.

### Phase 6 verification

Run `mvn clean verify` and use a disposable PostgreSQL database before deployment. Test all four priority values and ordering; stale version conflict; unauthorized department access; same-department assignment; invalid and inactive user rejection; cross-department transfer rejection for non-admin; transfer with open and completed tasks; conflict for an existing matching ticket or pending reply; original reply route isolation; concurrent transfer and ingress; user removal with active work; due/upcoming reminders; invalid reminder after due time; assignee scope and shared unassigned queue; acknowledgement; rescheduling; completed/closed suppression; restart persistence. Test V8 against a backup copy of the existing schema/data. The 152 Java files passed syntax parsing and 17 isolated reminder-policy checks passed. Full Maven/JUnit, SQL execution and integration/concurrency tests remain unverified in the current environment.


## V1.9 agent display-name correction

See [AGENT-DISPLAY-NAMES.md](AGENT-DISPLAY-NAMES.md). Deploy both corrected V1.9 archives together; no new database migration is required.

## Encrypted browser login

Deploy this release together with the cookie-aware UI. Use HTTPS for both the public site and the proxy connection to Spring Boot. Forward Cookie, both Set-Cookie headers and the X-Sophidesk headers unchanged. Disable caching of authentication responses. Keep the two custom headers out of cross-origin allowances.

1. GET /api/v1/auth/login-key returns a Base64 SPKI RSA public key and a single-use nonce valid for 90 seconds. Use one API instance or sticky routing between challenge and login. Restarting invalidates pending challenges.
2. POST /api/v1/auth/login as JSON with X-Sophidesk-Login set to 1. The only body field is encryptedPayload, a compact JWE with alg RSA-OAEP-256, enc A256GCM and kid equal to the nonce. The decrypted JSON carries username and password for normal BCrypt verification.
3. Login and refresh return sessionId and expiresIn. Send X-Sophidesk-Session with that ID alongside the browser cookies for protected calls and POST /api/v1/auth/refresh. Refresh takes no JSON token. Logout and password changes expire both cookies.
4. Verify login, /auth/me, rotation and logout through the actual HTTPS proxy. Upgrade old clients before use. With multiple instances, route each challenge and submission to the same instance.
