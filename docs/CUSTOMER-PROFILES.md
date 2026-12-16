# Sophidesk V1.7 — customer profiles

## Upgrade

- Stop the older backend and back up PostgreSQL. Use Backend and Frontend V1.7 together.
- Preserve `.env`, database credentials, JWT secret, encryption key, saved Graph authorization and sync cursor. Do not
  reset mail queues, reauthorize Graph unnecessarily or upload a new V27 CRM XML.
- Start the backend using Java 21 and Maven. Flyway applies `V13__customer_profiles.sql` once. Test the migration on a
  database copy before deploying to production. Keep the V1.6.1 database backup for rollback; do not simply restart the
  old backend against an upgraded database and assume compatibility.
- Build frontend with `npm install`, `npm test`, `npm run build` and serve `dist` through HTTPS Nginx. Keep Vite on
  localhost for local development.

## Customer details

Each customer profile has its own UUID, department, full name, email, primary phone, second phone, WhatsApp number 1,
WhatsApp number 2, and version. An incoming call creates a profile with phone 1 populated; incoming WhatsApp fills
primary phone and the first WhatsApp slot; incoming email fills the email. Other fields can remain empty until known. At
least one contact identifier is required when saving. Enter an international country code for non-UAE phones; UAE local
numbers are normalized automatically. Email matching is case-insensitive. The same number in phone and WhatsApp slots
counts as one identity.

Open a ticket and click **Add customer details** or **Edit customer**. The same form is available on the 3CX contact
page after a matching ticket exists. A contact lookup does not create tickets automatically; call journaling still
occurs at hang-up. The contact screen refreshes and offers an explicit manual enquiry if journaling is unavailable. The
Customer tickets tab lists open and closed related tickets subject to existing ticket permissions.

## Routing and ownership

- The backend finds the customer by any of the four saved numbers or saved email in the integration's department. Phone
  and WhatsApp share a normalized number identity namespace. Same department + same customer + active ticket -> append
  communication and task; no active ticket -> new OPEN ticket for the existing customer profile. If multiple active
  historical tickets exist, the latest is selected; no history is merged or deleted.
- Profiles are department-scoped, to preserve existing isolation. Integrations in different departments keep separate
  customer profiles/tickets. Super Admin transfer copies the source profile when no destination identity exists, or
  links the existing destination profile if exactly one matches; conflicting destination profiles and duplicate active
  tickets are rejected. This is not an organization-wide customer master.
- The original ticket and event addresses remain intact. Reply destinations continue to come from actual inbound events,
  not editable customer fields. The handling extension and A&S owner remain separate; after-call notifications still
  target the handling user. Customer profile editing requires TICKETS:READ and TICKETS:UPDATE, and access to that
  ticket. Shared profile edits affect the linked customer records in that department. Version and profile ID checks
  prevent overwriting a stale form; modifications are audited. Customer-ticket history applies the same visibility rules
  as tickets.
- Editing contacts replaces saved identifiers. Removing an identifier stops matching it automatically; historical event
  addresses remain. Blank slots can later be enriched by an observed contact or trusted A&S lookup. Completely new
  unknown numbers or emails cannot be inferred to be the same person until linked. An identifier already assigned to
  another customer is rejected with a conflict; no silent merge. If a provider resolves two identifiers belonging to
  different profiles, the email is imported through the original fallback workflow and the conflicting phone link is not
  applied.
- A&S classification remains on each ticket. Incoming call/WhatsApp phone and incoming sender email go through existing
  lookup rules; if unavailable, tickets remain PENDING, not NOT_REGISTERED. Trusted A&S name/phone enrichment fills
  missing profile slots without replacing manually entered names. New tickets do not blindly reuse stale classification.
  Graph reception and reply routing remain independent of A&S availability.

## Migration and existing records

V13 backfills live and historical non-deleted ticket rows with exact normalized phone or email. It associates email-only
tickets to a phone group only when the same email maps to exactly one phone in that department. Shared/ambiguous emails
do not merge different phone groups. Existing active or closed ticket rows, tasks and communication receipts are
preserved. If multiple historical email addresses exist for one phone group, the selected unambiguous email prefers
active tickets and then the latest updated ticket. Other historical emails remain searchable in the inbox by their
original ticket values; they are not automatically registered as additional profile aliases. Review conflicting/older
contact details manually. Soft-deleted tickets are not backfilled. Social handles without email/phone keep their
previous native routing.

## New endpoints

- `GET /api/v1/tickets/{ticketId}` includes `customerProfile` (nullable for old social-only tickets).
- `PUT /api/v1/tickets/{ticketId}/customer-profile`: full editable fields plus `profileId` (nullable only before profile
  creation) and `version`.
- `GET /api/v1/tickets/{ticketId}/customer-profile/tickets?page=0&size=25`: permitted related tickets, including closed.
- `GET /api/v1/inbox/contact?phone=%2B971501234567&page=0&size=25`: exact normalized phone/WhatsApp lookup, with
  existing inbox and ticket grants.

Example update for an existing profile (use actual UUID and version returned by GET):

```json
{
  "profileId": "11111111-1111-4111-8111-111111111111",
  "version": 0,
  "name": "Example Customer",
  "email": "customer@example.com",
  "phone1": "+971501234567",
  "phone2": "+971501234568",
  "whatsapp1": "+971501234569",
  "whatsapp2": null
}
```

## Acceptance testing

Use a disposable migrated database first. `verification/customer-profiles-smoke.sql` exercises alias uniqueness and
department foreign keys in a rolled-back transaction. It has not been run in the release environment. Run full
`mvn clean verify`, `npm test`, and `npm run build` before deployment. Then verify with a mapped agent:

1. Complete a journaled call to create a ticket. Confirm primary phone auto-fill and correct recipient popup.
2. Add name, email, second phone and optional WhatsApp numbers to the same profile.
3. Send a test email from the saved email, call the second phone, and receive a WhatsApp message from a saved WhatsApp
   number through integrations assigned to the same department. Confirm the same active ticket ID and new
   communication/task IDs.
4. Close the ticket, repeat a communication and verify the new OPEN ticket shares the same profile ID and the old ticket
   appears in Customer tickets.
5. Attempt to assign an identifier already on another profile; expect 409. Edit a stale form; expect 409. Verify another
   unauthorized user cannot open the ticket or history.
6. With A&S disabled, test Graph import/reply and phone/WhatsApp routing; classification remains PENDING. Enable the
   actual API later and verify background classification.

Live PostgreSQL, full Maven/Vite and provider tests remain required. No contact merging or organization-wide
cross-department identity directory is included.
