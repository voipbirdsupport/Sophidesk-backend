-- Record ownership changes atomically, including direct SQL ingest, classification and email assignment.
-- Existing owners are not notified retroactively. No personal message contents are copied.
CREATE TABLE ticket_assignment_notifications (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 ticket_id uuid NOT NULL REFERENCES tickets(id),
 recipient_user_id uuid NOT NULL REFERENCES app_users(id),
 department_id uuid NOT NULL REFERENCES departments(id),
 created_at timestamptz NOT NULL DEFAULT now(),
 read_at timestamptz,
 superseded_at timestamptz
);
CREATE INDEX idx_assignment_notice_recipient ON ticket_assignment_notifications(recipient_user_id,created_at DESC,id DESC) WHERE superseded_at IS NULL;
CREATE INDEX idx_assignment_notice_unread ON ticket_assignment_notifications(recipient_user_id,created_at DESC) WHERE read_at IS NULL AND superseded_at IS NULL;
CREATE INDEX idx_assignment_notice_ticket ON ticket_assignment_notifications(ticket_id) WHERE superseded_at IS NULL;

CREATE FUNCTION record_ticket_assignment_notice() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP = 'UPDATE' THEN
   IF NEW.assigned_user_id IS NOT DISTINCT FROM OLD.assigned_user_id
      AND NEW.department_id = OLD.department_id
      AND NEW.deleted_at IS NOT DISTINCT FROM OLD.deleted_at THEN
     RETURN NEW;
   END IF;
   UPDATE ticket_assignment_notifications SET superseded_at=now()
    WHERE ticket_id=NEW.id AND superseded_at IS NULL;
 END IF;
 IF NEW.assigned_user_id IS NOT NULL AND NEW.deleted_at IS NULL
    AND NEW.status IN ('OPEN','IN_PROGRESS') THEN
   INSERT INTO ticket_assignment_notifications(ticket_id,recipient_user_id,department_id)
    VALUES (NEW.id,NEW.assigned_user_id,NEW.department_id);
 END IF;
 RETURN NEW;
END;
$$;
CREATE TRIGGER trg_ticket_assignment_notice
 AFTER INSERT OR UPDATE OF assigned_user_id,department_id,deleted_at ON tickets
 FOR EACH ROW EXECUTE FUNCTION record_ticket_assignment_notice();
