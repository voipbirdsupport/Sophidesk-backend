# Sophidesk V1.9 - Agent display-name correction

This is the corrected V1.9 release (the application version is unchanged).

- Ticket list/detail, task list/reminders, sales opportunity owner, contact lookup and pending-email rows display the
  names carried by authorized API responses. Existing IDs remain unchanged for routing and updates. An assigned record
  with a missing name shows Unknown user, not Unassigned or a UUID fragment.
- GET /api/v1/tickets/department-options returns paginated id/name/active records for active departments in the current
  agent's membership; Super Admin can list all departments. Ticket read/create/update authority (or Super Admin) is
  required. Administrative APIs, ticket visibility rules, assignment validation and authentication remain unchanged.
- No database migration is needed beyond the V1.9 baseline (V15). Do not reset the database or regenerate integration
  credentials. Deploy both corrected ZIPs together.

## Staging acceptance checks

1. Log in as an agent with Tickets:READ, without USERS:READ or DEPARTMENTS:READ. Confirm the Tickets list and detail
   show actual department and assignee names. Confirm an unassigned ticket still says Unassigned.
2. Confirm department options contain only active memberships; reports and manual ticket forms use the same names. Try
   requesting an unrelated ticket and the administrative user/department APIs as the agent; access rules must still
   apply.
3. Confirm task/reminder and opportunity owner labels, the contact lookup, and pending-email list. Test Super Admin
   assignment and transfers and verify notifications still work.
4. Confirm renamed department/user labels are returned on the next record refresh. A historical assignee may be shown
   even if no longer eligible for new assignments.

## Verification in this environment

- Java 21 parse-only validation passed for 205 Java source/test files. New JUnit service tests for membership scope and
  ticket response mapping are included but were not executed (Maven is unavailable).
- All 70 frontend Node tests passed, including 4 new name/permission contract checks. JavaScript/JSX syntax and relative
  imports were checked.
- All existing database migrations and the 3CX V27 XML remain byte-identical to the original V1.9 archives.
- Full dependency-resolved Maven and Vite builds, live database/API tests and browser verification remain pending.
