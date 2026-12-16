-- Run ONLY in a fresh disposable migrated database; does not keep fixtures.
BEGIN;
INSERT INTO departments(id,created_at,updated_at,version,code,name,active)
VALUES ('00000000-0000-0000-0000-000000000010',now(),now(),0,'TEST_DEPT','Test',true);
INSERT INTO app_users(id,created_at,updated_at,version,username,email,display_name,password_hash,extension,active,system_admin,token_version)
VALUES ('00000000-0000-0000-0000-000000000001',now(),now(),0,'zakir','zakir@example.test','Zakir','x','720',true,false,0),
 ('00000000-0000-0000-0000-000000000002',now(),now(),0,'waqas','waqas@example.test','Waqas','x','721',true,false,0);
INSERT INTO user_departments SELECT id,'00000000-0000-0000-0000-000000000010' FROM app_users;
INSERT INTO tickets(id,created_at,updated_at,version,source_key,external_event_id,event_fingerprint,subject,channel,customer_type,classification_state,status,priority,department_id)
VALUES ('00000000-0000-0000-0000-000000000100',now(),now(),0,'test','lead','test','Dream Land','EMAIL','LEAD','CLASSIFIED','OPEN','NORMAL','00000000-0000-0000-0000-000000000010');
INSERT INTO ticket_tasks(id,created_at,updated_at,version,ticket_id,title,status)
VALUES (gen_random_uuid(),now(),now(),0,'00000000-0000-0000-0000-000000000100','Follow up','OPEN'),
(gen_random_uuid(),now(),now(),0,'00000000-0000-0000-0000-000000000100','History','COMPLETED');
DO $$ BEGIN
 IF (SELECT count(*) FROM sales_opportunities WHERE owner_id IS NULL AND stage='OPEN')<>1 THEN RAISE EXCEPTION 'SYSTEM lead missing';END IF;
 IF (SELECT count(*) FROM ticket_assignment_notifications)<>0 THEN RAISE EXCEPTION 'SYSTEM notification';END IF;
END $$;
UPDATE tickets SET assigned_user_id='00000000-0000-0000-0000-000000000001';
DO $$ BEGIN
 IF (SELECT count(*) FROM sales_opportunities WHERE owner_id='00000000-0000-0000-0000-000000000001')<>1 THEN RAISE EXCEPTION 'Lead ownership';END IF;
 IF (SELECT count(*) FROM ticket_tasks WHERE assigned_user_id='00000000-0000-0000-0000-000000000001' AND status='OPEN')<>1 THEN RAISE EXCEPTION 'Task ownership';END IF;
 IF (SELECT count(*) FROM ticket_assignment_notifications WHERE superseded_at IS NULL AND read_at IS NULL)<>1 THEN RAISE EXCEPTION 'Notice';END IF;
 IF (SELECT count(*) FROM ticket_tasks WHERE assigned_user_id IS NULL AND status='COMPLETED')<>1 THEN RAISE EXCEPTION 'History changed';END IF;
END $$;
UPDATE tickets SET assigned_user_id=assigned_user_id;
UPDATE sales_opportunities SET stage='WON';
UPDATE tickets SET assigned_user_id='00000000-0000-0000-0000-000000000002';
DO $$ BEGIN
 IF (SELECT count(*) FROM ticket_assignment_notifications WHERE superseded_at IS NULL AND recipient_user_id='00000000-0000-0000-0000-000000000002')<>1 THEN RAISE EXCEPTION 'Replacement notification'; END IF;
 IF (SELECT count(*) FROM sales_opportunities WHERE owner_id='00000000-0000-0000-0000-000000000001' AND stage='WON')<>1 THEN RAISE EXCEPTION 'Final history changed'; END IF;
 IF (SELECT count(*) FROM ticket_tasks WHERE assigned_user_id='00000000-0000-0000-0000-000000000002' AND status='OPEN')<>1 THEN RAISE EXCEPTION 'Task reassignment';END IF;
END $$;

ROLLBACK;
