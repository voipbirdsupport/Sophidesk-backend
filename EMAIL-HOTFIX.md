# V1.6.1 email hotfix — upgrade and smoke test

1. Back up PostgreSQL. Stop the old Spring Boot process. Preserve the existing `.env`, custom configuration, database,
   encryption key and OAuth callback. Do not copy old Java sources over the updated ones.
2. Start the V1.6.1 backend using JDK 21. No schema migration is added. Use Frontend V1.6 unchanged.
3. Confirm the Graph account remains Active. Open Tickets and Omnichannel inbox (Email), then refresh. An already-staged
   READY email should be imported on a subsequent identity worker poll. The default interval is two seconds; a backlog,
   retry delay or import error may take longer.
4. Check the queue and ticket:

```sql
SELECT j.sender,j.subject,j.status AS import_status,j.attempts,
       j.ticket_id,t.status AS ticket_status,t.customer_type,
       t.classification_state,c.status AS classification_job_status,j.last_error
FROM email_identity_jobs j
LEFT JOIN tickets t ON t.id=j.ticket_id
LEFT JOIN classification_jobs c ON c.ticket_id=t.id
ORDER BY j.occurred_at DESC LIMIT 20;
```

With no A&S configured, expect `SUCCEEDED`, a ticket UUID, `OPEN` for a new ticket, `PENDING` customer type,
`AWAITING_PHONE` classification state, and a `READY` classification job. Existing active tickets may retain their
classification/status. A&S absence is not evidence of NOT_REGISTERED. A new message from an existing email sender adds
an activity and task to the active ticket in the department. Existing source/receipt deduplication is unchanged.

5. Reply to your own test message from the open ticket or inbox. A Graph message is now eligible for reply. Verify real
   delivery and completed history. Provider acceptance alone is not delivery confirmation.
6. Later configure the real A&S adapter. Pending email classification jobs are eligible when email lookup is enabled;
   failures back off and retry. No automated ticket merging is performed when the newly resolved phone already belongs
   to another active ticket.

Look for `Email ticket imported without A&S lookup` in the console. If no ticket is created, check queue status,
`last_error`, active department and application logs. Do not manually set queue status to SUCCEEDED.
