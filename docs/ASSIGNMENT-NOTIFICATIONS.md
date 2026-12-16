# V1.9 — Ticket assignment notifications

V15 adds `ticket_assignment_notifications`. The AFTER INSERT/UPDATE trigger records real assignment changes atomically
with the ticket. This covers manual changes, call handling, customer classification and verified reply assignment,
regardless of JPA or JDBC code path. Unchanged ownership does not generate another notice. Old notifications are
superseded on reassignment, transfer, unassignment or soft deletion. Existing assigned tickets are not backfilled; a new
ownership change is required.

- The recipient is the current ticket assignee, not everyone in the department. All list and read operations are limited
  to the current user with TICKETS:READ (or Super Admin) and current active department membership. Super Admin does not
  get other users' personal notifications. Existing ticket access and call-follow-up rules are unchanged.
- Header polling: every 5 seconds while the page is visible. Badge shows exact unread assignment count, with display
  capped at 99+. Latest 25 visible notifications (unread first) are shown. Opening a notification marks it read. Mark
  all read clears the current user's visible unread assignments. Task reminders remain separately accessible inside the
  bell; their due count is not mixed into the assignment badge.
- This is an in-app notification, not email, SMS, or browser push. A logged-out or closed browser will see the persisted
  count on next login.
- A real newly journaled ticket has status OPEN. Contact lookup sorts active tickets before closed history. When no
  visible ticket exists, the contact screen offers a manual New ticket action to authorized users; it does not claim
  that a ticket exists before the journal arrives. Manual creation still uses existing identity reuse rules and access
  checks.

## API

- GET `/api/v1/notifications/assignments` — `{unreadCount,items}`
- POST `/api/v1/notifications/assignments/{id}/read` — `{updated}`
- POST `/api/v1/notifications/assignments/read-all` — `{updated}`

No user ID is supplied by clients. The authenticated principal determines the recipient. No JWT or integration
credential is persisted in these rows. No provider changes or extra permissions are needed for the existing Graph and
V27 integrations.

## Upgrade and verification

1. Back up PostgreSQL. Stop the prior backend, preserve the existing `.env`, DB credentials and integration encryption
   key, and deploy V1.9. Flyway applies V15; V1–V14 are unchanged. Do not delete the database or reconnect Graph.
2. Run `mvn clean verify`. Build and deploy Frontend V1.9 with `npm install`, `npm test` and `npm run build` from a
   trusted machine. Use Nginx for LAN deployment, not a network-exposed Vite dev server.
3. Create an unassigned ticket and assign it to Agent A. Agent A should see 1; Agent B should not see a notice. Assign a
   second ticket to A and verify 2. Open one notice to reduce it to 1. Reassign the second ticket to B and verify only B
   sees its new notice. Read all on B. Reload and verify state persists. Test a verified inbound 3CX assignment and an
   email reply assignment as well.
4. Test the contact page before and after journaling a new number, and the inbox and ticket details at narrow and wide
   viewport widths. A new manual ticket is saved as OPEN (or the existing active ticket is reused). Verify other agent
   permissions remain intact.
5. For a disposable PostgreSQL 16+ instance, run
   `psql -v ON_ERROR_STOP=1 -f verification/assignment-notifications-smoke.sql` from the backend root. The smoke test
   creates an isolated schema in a transaction and rolls it back. It is provided but was not run in this build
   environment.

The new migration, complete Maven build, Vite production build and live integration/UI verification must be tested on a
staging installation before production.
