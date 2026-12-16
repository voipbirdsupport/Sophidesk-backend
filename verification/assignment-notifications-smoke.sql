-- Run in a disposable PostgreSQL 16+ database with psql -v ON_ERROR_STOP=1 -f verification/assignment-notifications-smoke.sql.
-- A separate test schema and minimal tables isolate this check. Nothing is committed.
BEGIN;
CREATE SCHEMA sophidesk_v19_notification_test;
SET LOCAL search_path TO sophidesk_v19_notification_test, public;
CREATE TABLE app_users(id uuid PRIMARY KEY, active boolean NOT NULL DEFAULT true, deleted_at timestamptz);
CREATE TABLE departments(id uuid PRIMARY KEY, active boolean NOT NULL DEFAULT true);
CREATE TABLE user_departments(user_id uuid REFERENCES app_users, department_id uuid REFERENCES departments, PRIMARY KEY(user_id,department_id));
CREATE TABLE tickets(id uuid PRIMARY KEY, assigned_user_id uuid REFERENCES app_users, department_id uuid NOT NULL REFERENCES departments, deleted_at timestamptz, status text NOT NULL, subject text NOT NULL DEFAULT 'test', channel text NOT NULL DEFAULT 'CALL');
\ir ../src/main/resources/db/migration/V15__ticket_assignment_notifications.sql
INSERT INTO app_users(id) VALUES ('00000000-0000-0000-0000-000000000001'),('00000000-0000-0000-0000-000000000002');
INSERT INTO departments(id) VALUES ('00000000-0000-0000-0000-000000000010');
INSERT INTO user_departments SELECT id,'00000000-0000-0000-0000-000000000010' FROM app_users;
-- Unassigned insert produces no notice. Assignment, duplicate update, read, transfer, unassign, deletion.
INSERT INTO tickets(id,department_id,status) VALUES ('00000000-0000-0000-0000-000000000100','00000000-0000-0000-0000-000000000010','OPEN');
DO $$ BEGIN IF (SELECT count(*) FROM ticket_assignment_notifications)<>0 THEN RAISE EXCEPTION 'Unassigned notice'; END IF; END $$;
UPDATE tickets SET assigned_user_id='00000000-0000-0000-0000-000000000001';
UPDATE tickets SET assigned_user_id=assigned_user_id;
DO $$ BEGIN IF (SELECT count(*) FROM ticket_assignment_notifications)<>1 THEN RAISE EXCEPTION 'Duplicate assignment notice'; END IF; END $$;
INSERT INTO tickets(id,department_id,status,assigned_user_id) VALUES ('00000000-0000-0000-0000-000000000101','00000000-0000-0000-0000-000000000010','OPEN','00000000-0000-0000-0000-000000000001');
DO $$ BEGIN IF (SELECT count(*) FROM ticket_assignment_notifications WHERE read_at IS NULL AND superseded_at IS NULL)<>2 THEN RAISE EXCEPTION 'Unread count should be 2'; END IF; END $$;
UPDATE ticket_assignment_notifications SET read_at=now() WHERE ticket_id='00000000-0000-0000-0000-000000000100';
DO $$ BEGIN IF (SELECT count(*) FROM ticket_assignment_notifications WHERE read_at IS NULL AND superseded_at IS NULL)<>1 THEN RAISE EXCEPTION 'Unread count should be 1'; END IF; END $$;
UPDATE tickets SET assigned_user_id='00000000-0000-0000-0000-000000000002' WHERE id='00000000-0000-0000-0000-000000000101';
DO $$ BEGIN
 IF (SELECT count(*) FROM ticket_assignment_notifications WHERE recipient_user_id='00000000-0000-0000-0000-000000000001' AND superseded_at IS NULL AND read_at IS NULL)<>0 THEN RAISE EXCEPTION 'Old recipient still has unread notice'; END IF;
 IF (SELECT count(*) FROM ticket_assignment_notifications WHERE recipient_user_id='00000000-0000-0000-0000-000000000002' AND superseded_at IS NULL AND read_at IS NULL)<>1 THEN RAISE EXCEPTION 'New recipient notice missing'; END IF;
END $$;
UPDATE tickets SET deleted_at=now() WHERE id='00000000-0000-0000-0000-000000000101';
UPDATE tickets SET assigned_user_id=NULL WHERE id='00000000-0000-0000-0000-000000000100';
DO $$ BEGIN IF (SELECT count(*) FROM ticket_assignment_notifications WHERE superseded_at IS NULL)<>0 THEN RAISE EXCEPTION 'Stale notice after delete or unassign'; END IF; END $$;
ROLLBACK;
\echo Assignment notification trigger smoke checks passed
