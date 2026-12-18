# Sophidesk V2.2 — WhatsApp bot, registration and media

This is based on Backend V2 (standalone) and Frontend V2.1. No SaaS modules were introduced. Existing V1–V16 Flyway migrations are untouched; V17 adds new tables only. Keep the existing database, JWT secret, encrypted-integration credential key, service account and application.properties values. Back up PostgreSQL before migration.

## Deploy
1. Stop the old backend. On a staging copy of the existing database, run `mvn clean verify` using JDK 21, then `mvn clean package -DskipTests`.
2. Run `java -jar target/sophidesk-2.2.0-SNAPSHOT.jar` with the same external configuration and environment used by V2. V17 should be automatically applied by Flyway. Do not delete existing tables or rerun old migrations manually.
3. Deploy matching Frontend V2.2 (build with `npm ci && npm run build`). The old signed Meta webhook URL is unchanged.
4. Super Admin > Administration > WhatsApp Bot. Select the WhatsApp integration, set welcome/returning/no-name/completion text, configure the idle interval, add/edit/reorder/delete questions, save and enable. It is disabled by default.
5. Messages arriving through a configured active Meta integration use the normalized sender number and that integration department's existing `customer_identifiers` / `customer_profiles`. No A&S or other external customer lookup is used in the bot flow. The one NAME question populates a previously empty local profile name; other custom questions are retained in ticket registration transcript. Existing profile names are not overwritten. One personalized greeting is sent per new conversation after the configured idle interval, not for each message. Known customers reuse open tickets. Unknown customers with an existing active ticket are handed to that ticket without asking registration questions.
6. A first-time customer without an open ticket receives the welcome and question sequence. Once answers are collected, a single registration communication/task and ticket (or existing active ticket) are created with the transcript. Early messages are retained; a non-text message, "agent"/"human" request during registration, idle timeout or bot disabling hands the incomplete registration to the team rather than discarding it. Active registrations retain a snapshot of the question configuration. Bot-enabled new WhatsApp tickets do not enqueue an external classification lookup; classification remains pending/unclassified. Existing classification jobs and other integrations retain their legacy behavior.
7. In Ticket > Activity history, view WhatsApp registration responses and image/document attachments. In Replies, choose a valid WhatsApp route and attach JPG/PNG (5 MiB) or PDF/TXT/Office document (16 MiB), optionally with caption. The server uses the original integration and recipient, validates authorization, file type/signature and the 24-hour reply window. Storage is in PostgreSQL; images are previewed with authenticated blob requests. Documents download as attachments. The existing outbound queue records provider acceptance and status. The bot/media worker never automatically repeats ambiguous sends.
8. Inbound supported images/documents received after V2.2 are fetched from Meta asynchronously and retained. Historical media IDs from V2 are not backfilled. Unsupported files/audio/video/stickers remain text references. Verify Nginx or other reverse proxy allows at least 18 MB request size, e.g. `client_max_body_size 18m;`. Set appropriate DB storage, backups and retention policy. Office documents are not malware-scanned; open only trusted attachments or deploy a malware scanner before production.

## Verification checklist
- New sender: welcome, name, custom questions, completion; one ticket; transcript and profile name visible.
- Same sender after idle: name greeting from DB, no external lookup, existing OPEN ticket reused.
- Same sender without idle: no repeated greeting, normal agent ticket communication.
- Disable bot and test legacy message ingestion; replay the same event ID, no duplicate registration or ticket.
- Create/change/reorder/delete questions as Super Admin; verify non-admin cannot modify settings.
- Send and receive JPG, PNG, PDF and a document; check preview/download authorization, file-size errors, reply window, delivery status and polling.
- Restart backend during collection and verify remaining questions; leave registration unanswered to test timeout handoff.
- Verify 3CX journaling, Graph email, ticket access, permissions and reports on staging before production.

## Validation performed
Frontend production build and all 78 Node regression tests passed. Java syntax was parsed (221 sources, zero syntax errors). V17 migration, timeout selection and outbox claim passed on embedded PostgreSQL with minimal prerequisite tables. Full Maven dependency resolution was blocked in the build environment, so backend compilation/JUnit and PostgreSQL/Meta integration tests must be run on your server/staging environment before deployment.
