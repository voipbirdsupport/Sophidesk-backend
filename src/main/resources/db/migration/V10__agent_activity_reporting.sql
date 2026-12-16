-- Preserve event attribution independently of mutable ticket/task ownership.
ALTER TABLE communication_events ADD COLUMN agent_user_id uuid REFERENCES app_users(id);
ALTER TABLE communication_events ADD COLUMN call_ended_at timestamptz;
ALTER TABLE communication_events ADD CONSTRAINT chk_call_end_after_start CHECK(call_ended_at IS NULL OR (channel='CALL' AND call_ended_at>=occurred_at));
-- Reliable historical attribution only; do not infer actual agent from current extension or assignee.
UPDATE communication_events e SET agent_user_id=f.user_id FROM call_followups f WHERE e.id=f.event_id AND e.channel='CALL' AND e.event_type IN ('INBOUND_ANSWERED','OUTBOUND_ANSWERED','OUTBOUND_UNANSWERED');
UPDATE communication_events e SET agent_user_id=o.requested_by FROM outbound_messages o WHERE e.id=o.event_id AND o.status='SENT' AND e.agent_user_id IS NULL;
-- Older rows have no structured hang-up timestamp; leave NULL and exclude from response timing.
CREATE INDEX idx_events_agent_ticket_time ON communication_events(agent_user_id,ticket_id,occurred_at,id);
CREATE INDEX idx_events_call_end ON communication_events(call_ended_at) WHERE call_ended_at IS NOT NULL;
CREATE INDEX idx_audit_ticket_closure ON audit_events(occurred_at,actor_id,entity_id) WHERE entity_type='TICKET' AND action IN ('CLOSE_TICKET','CLOSE_LEAD_TICKET');
