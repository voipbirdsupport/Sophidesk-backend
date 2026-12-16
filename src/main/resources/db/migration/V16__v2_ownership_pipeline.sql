-- V2: preserve all prior migrations and final opportunity/task history.
-- An active LEAD or OPPORTUNITY gets exactly one pipeline record, even when SYSTEM owns it.
CREATE FUNCTION sync_v2_ticket_work() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.deleted_at IS NOT NULL THEN RETURN NEW; END IF;
 IF NEW.status IN ('OPEN','IN_PROGRESS') AND NEW.customer_type IN ('LEAD','OPPORTUNITY') THEN
   INSERT INTO sales_opportunities(id,created_at,updated_at,version,ticket_id,stage,owner_id)
   VALUES(gen_random_uuid(),now(),now(),0,NEW.id,'OPEN',NEW.assigned_user_id)
   ON CONFLICT(ticket_id) DO NOTHING;
 END IF;
 IF TG_OP='UPDATE' THEN
   IF NEW.assigned_user_id IS DISTINCT FROM OLD.assigned_user_id OR NEW.department_id IS DISTINCT FROM OLD.department_id THEN
     UPDATE ticket_tasks SET assigned_user_id=NEW.assigned_user_id,reminder_acknowledged_at=NULL,updated_at=now(),version=version+1
       WHERE ticket_id=NEW.id AND status IN ('OPEN','IN_PROGRESS') AND assigned_user_id IS DISTINCT FROM NEW.assigned_user_id;
     UPDATE sales_opportunities SET owner_id=NEW.assigned_user_id,updated_at=now(),version=version+1
       WHERE ticket_id=NEW.id AND stage NOT IN ('WON','LOST') AND owner_id IS DISTINCT FROM NEW.assigned_user_id;
   END IF;
 END IF;
 RETURN NEW;
END;
$$;
CREATE TRIGGER trg_v2_ticket_work AFTER INSERT OR UPDATE OF assigned_user_id,department_id,customer_type,status ON tickets
 FOR EACH ROW EXECUTE FUNCTION sync_v2_ticket_work();
INSERT INTO sales_opportunities(id,created_at,updated_at,version,ticket_id,stage,owner_id)
 SELECT gen_random_uuid(),created_at,now(),0,id,'OPEN',assigned_user_id FROM tickets
 WHERE deleted_at IS NULL AND status IN ('OPEN','IN_PROGRESS') AND customer_type IN ('LEAD','OPPORTUNITY')
 ON CONFLICT(ticket_id) DO NOTHING;
UPDATE sales_opportunities o SET owner_id=t.assigned_user_id,updated_at=now(),version=o.version+1
 FROM tickets t WHERE o.ticket_id=t.id AND t.deleted_at IS NULL AND o.stage NOT IN ('WON','LOST')
 AND o.owner_id IS DISTINCT FROM t.assigned_user_id;
CREATE INDEX idx_v2_ticket_owner_created ON tickets(assigned_user_id,created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX idx_v2_task_ticket_created ON ticket_tasks(ticket_id,created_at DESC);
CREATE INDEX idx_v2_event_ticket_occurred ON communication_events(ticket_id,occurred_at DESC);
CREATE INDEX idx_v2_pipeline_owner_created ON sales_opportunities(owner_id,created_at DESC);

UPDATE ticket_tasks k SET assigned_user_id=t.assigned_user_id,updated_at=now(),version=k.version+1
 FROM tickets t WHERE t.id=k.ticket_id AND t.deleted_at IS NULL AND t.status IN ('OPEN','IN_PROGRESS')
 AND k.status IN ('OPEN','IN_PROGRESS') AND k.assigned_user_id IS NULL AND t.assigned_user_id IS NOT NULL;
