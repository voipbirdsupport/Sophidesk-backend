# Sophidesk V2 — upgrade and acceptance guide

## Upgrade from V1.9 Updated

1. Back up the existing PostgreSQL database and current backend/React deployment. Stop the existing backend before
   replacing its source/JAR.
2. Keep the existing DB URL, credentials, JWT secret, integration encryption key and provider configurations; do not
   recreate the database. V1–V15 are unchanged. Flyway applies V16 on first start. Review the SQL migration before
   deploying.
3. Build backend with JDK 21 and Maven: `mvn clean package`. Run `java -jar target/sophidesk-2.0.0-SNAPSHOT.jar` using
   your existing environment. No compiled backend JAR is bundled; the Maven build must complete in your environment.
4. Frontend: `npm ci` then `npm run build`; deploy `dist/` to your existing Nginx/Vite host. A built dist is included.
   Rebuild with your correct Vite environment if the API base differs. Preserve Sophidesk / powered by VOIPBIRD
   branding.
5. The original V27 3CX CRM XML is bundled, unchanged, at backend `docs/3cx-call-journaling.xml` and frontend
   `public/3cx-call-journaling.xml`. If already using V27, no template change is required. Enable call journaling with
   the existing integration ID/key and use exactly one active template.

## Ownership and visibility

- SYSTEM is a UI name for NULL ticket/pipeline ownership; no synthetic employee account is created. Ordinary users
  cannot list or open SYSTEM tickets or another employee's tickets even within their own department. The administrator
  sees all and can assign active tickets using the inline **Assign to** dropdown. Other agents lose access on
  reassignment and cannot change ticket or pipeline ownership through direct APIs.
- A verified Graph reply can claim SYSTEM work using the exact active employee email, department membership, permissions
  and trusted Microsoft internal sender evidence (from/sender equality and authenticated headers). A sent Sophidesk
  reply is attributed to its authenticated requester. A signature, quoted From line, CC or display name never
  establishes ownership. Existing ownership is not silently replaced by a later reply. Admin assignment remains
  authoritative; an explicit unassign permits newer verified replies to claim the work. The connected mailbox must
  actually contain the reply; this cannot discover private messages not visible to Graph. The existing Graph
  history/backfill remains available.
- A verified 3CX journal with a real mapped active employee extension claims SYSTEM work when an inbound/outbound call
  is answered; missed/unsuccessful calls do not claim it. The call journal still records the actual mapped handler even
  on another employee's ticket. Manual agents creating new tickets own their new ticket. Existing owner never changes
  due to a later communication. For non-lead classified customers the existing A&S customer owner fallback is retained.
- V16 makes active task and nonfinal pipeline owner synchronization atomic on ticket reassignment. Completed and
  cancelled tasks and final WON/LOST opportunity owners remain historical. Existing nonfinal pipeline owner is aligned
  to the ticket owner during upgrade. Existing unowned open tasks are aligned to their owned active ticket. Existing V15
  notification trigger is retained, including superseding old recipient notices, unread counts and persistent read
  state.
- Classified LEAD and OPPORTUNITY active tickets create one OPEN pipeline item, even if no employee has made contact
  yet. PENDING, NOT_REGISTERED, NONRMN and other categories are not guessed to be sales leads. Existing eligible active
  tickets are backfilled without duplicate opportunities. Admin can change pipeline ownership via the editor; this uses
  the same ticket assignment path. An established ticket owner is preserved until an admin reassigns. For older leads
  select All dates or a historic range.
- Agent task and communication history within their authorized ticket retains real historical handler information; no
  cross-owner ticket access is granted by task participation. Performance activity is aggregated by actual actor in
  permitted departments, while ticket counts are current ownership scoped. Pending email resolution and audit logs are
  administrator-only.
- Notifications poll every five seconds while the app is active; no external SMS/email notification is claimed. The
  existing bell keeps unread counts beyond date filters.

## UAE operational date filters

Tickets, sales pipeline, tasks, inbox (last activity), pending email (received), contact lookup, related tickets,
communication events, email-thread history, outbound replies, reminders (scheduled time), and audit lists default to the
UAE calendar day. Dates are filtered on the server before count/pagination. The UI has Today, All dates and From/To
Apply. Closed history is still available by selecting the appropriate dates. The reminder bell includes all overdue
reminders, not just today's table. Master data and single-record fetches are not date filtered. The existing performance
report uses its separate date range and current ticket snapshot.
API list parameters: `range=today` (default), `range=all`, or `from=2026-12-10&to=2026-12-16`. Date comparisons are
start-inclusive and next-day-end-exclusive in Asia/Dubai (UTC+4). Invalid ranges return HTTP 400. No database times are
converted or rewritten.

## Acceptance checks on staging

- Admin: unassigned lead displays SYSTEM; pipeline shows its customer/subject. Assign to Zakir and confirm owner in
  ticket/tasks/pipeline. Zakir receives one unread notification; Waqas cannot list or GET the ticket.
- Reassign to Waqas; verify Zakir's notice is superseded, Waqas gets one new unread notification, and previous completed
  events retain their handler.
- Configure employee work emails/extensions with correct department permissions. Send a trusted, visible Graph reply to
  an unassigned ticket; check owner and completed event. Try a quoted/spoofed sender: it must not claim ownership.
- Test 3CX V27 answered inbound and outbound after hang-up, plus missed and unanswered calls. Verify phone history and
  actor. An unanswered inbound/outbound does not claim SYSTEM.
- Test records on both sides of 20:00 UTC (midnight in Dubai), use today, custom interval and all dates. Ensure totals
  and paging match. Confirm old customer history is retrievable with All dates.
- Test with an existing database copy first; no production endpoint has been accessed here.

