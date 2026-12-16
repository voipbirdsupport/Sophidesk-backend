# Sophidesk V1.8 — Outlook conversation history and email reply assignment

Upgrade from V1.7 using the complete backend and frontend together. Back up PostgreSQL, keep the existing
environment/configuration and encryption key, and do not reset Graph consent, its Inbox cursor, or email identity jobs.
Flyway V14 adds thread metadata and separate message history. V1–V13 are unchanged.

## What is imported

V1.7 imported individual Inbox delta messages and saved their full text (including quoted earlier replies). V1.8
continues ordinary Inbox import. For an imported Graph email, the new worker records the provider conversation ID, then
queries `/me/messages` with a `conversationId` filter. It follows bounded result pages and retrieves each available real
message with its unique body, From, sender, To, CC, subject, and sent timestamp. `uniqueBody` is preferred; full text or
a marked preview is used if it is unavailable. No remote HTML is rendered, and attachments remain in Outlook.

Existing Graph email jobs are discovered through their stored Internet Message-ID. The immutable message ID hash must
match the old receipt before a thread is bound. Old messages whose original provider item or identifier is no longer
accessible cannot be reconstructed automatically. A quote in an email is never converted into a fabricated separate
message.

The worker processes a bounded page per enabled Graph mailbox per scheduled poll. Active threads are revisited
periodically (at least 120 seconds after a completed scan, plus scheduling/queue delay). Historical messages in an
anchored conversation may be older than the original NEW_ONLY import cutoff. The first successfully linked ticket is the
canonical thread owner; an ambiguous or later separate ticket is not silently merged or granted another ticket's
historical thread. Closed tickets keep their original history, not future replies after closure. Ordinary customer
identity matching and ticket creation remain unchanged. This patch does not import every unrelated historical message or
create new tickets from unrelated Sent Items.

## Assignment

- A successful email reply submitted in Sophidesk uses the authenticated requesting user, not the generic mailbox
  address. The existing outbound queue still records the accepted reply and completed task.
- For an actual Outlook reply copied to the connected Microsoft 365 mailbox, the sender and From must agree, match the
  mailbox's domain, differ from the generic connected mailbox, and have an internal Exchange transport authentication
  marker. The reply must address the customer associated with one unambiguous active thread. Only an exact, active
  Sophidesk user email in the ticket department with the necessary read permissions is eligible. The original ticket
  remains; eligible newer replies assign it to the responding user, while unassigned tickets may be assigned from older
  verified history.
- Do not infer an employee's identity from quoted signatures, addresses in the body, a generic Send As mailbox, or an
  unverified From address. If the actual internal actor is not available or eligible, retain history without guessing
  assignment. An unanchored message continues the normal Inbox import route. If Waqas sends only from his private
  mailbox and no copy is visible to this connected mailbox, the support Graph token cannot retrieve it. CC the connected
  mailbox or use an authorized connected mailbox workflow.
- `GRAPH_TRUST_INTERNAL_HEADERS=true` is intended only for Microsoft 365 environments where Exchange transport removes
  forged organization authentication headers from untrusted messages. Set it to `false` if your mail routing does not
  provide that guarantee. The in-app sender attribution works independently of this setting.
- Historical messages are stored separately from operational tasks. Verified internal replies observed after the active
  ticket opened can create a completed activity/task, deduplicated within the thread; the original CRM-originated sent
  activity is reused by Message-ID when available. No old incoming tasks are manufactured by historical backfill. The
  existing KPI query counts attributable observed outgoing email activities. Unassigned open tasks are assigned when the
  ticket receives an eligible responder; existing assigned task history is preserved.

## UI and test

Use Omnichannel inbox → open the conversation. The Email conversation panel shows individual collapsible emails, newest
first, with actual sender details and any identified responder. The original communication log remains available and
long email bodies collapse by default. Thread history requires both TICKETS:READ and INBOX:READ, with the existing
ticket access policy enforced on the backend.

1. Start both V1.8 applications against a backup of the existing database and confirm Flyway V14 succeeds.
2. Confirm the Microsoft Graph integration is active. No new OAuth scopes or PowerShell changes are required.
3. Open the existing test conversation and refresh after synchronization. Compare individual messages against Outlook.
4. Have an eligible user reply to the customer and CC the connected support mailbox. Verify the ticket assignee changes
   to that user and the reply is shown. Also test a reply through Sophidesk.
5. Verify an address merely mentioned in an email does not assign a ticket, duplicate polling does not create duplicate
   tasks, and agents cannot read unrelated restricted tickets.

```sql
SELECT g.ticket_id,g.updated_at,count(m.id) AS messages
FROM graph_email_threads g LEFT JOIN graph_email_thread_messages m ON m.thread_id=g.id
GROUP BY g.ticket_id,g.updated_at ORDER BY g.updated_at DESC;

SELECT t.id,t.subject,t.status,u.display_name AS assignee,t.email_reply_assigned_at
FROM tickets t LEFT JOIN app_users u ON u.id=t.assigned_user_id
WHERE t.deleted_at IS NULL ORDER BY t.updated_at DESC LIMIT 20;
```

The included isolated checks verify URL/identity policies, not live Exchange authenticity, SQL execution, or Maven
compilation. Test the complete application on a backup before production.
