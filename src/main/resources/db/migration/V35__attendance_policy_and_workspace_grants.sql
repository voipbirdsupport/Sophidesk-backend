ALTER TABLE attendance_office
    ADD COLUMN latitude double precision CHECK (latitude BETWEEN -90 AND 90),
    ADD COLUMN longitude double precision CHECK (longitude BETWEEN -180 AND 180),
    ADD COLUMN radius_m integer NOT NULL DEFAULT 150 CHECK (radius_m BETWEEN 10 AND 10000),
    ADD CHECK ((latitude IS NULL) = (longitude IS NULL));

ALTER TABLE attendance_shifts
    ADD COLUMN status text NOT NULL DEFAULT 'PRESENT' CHECK (status IN ('PRESENT','ABSENT')),
    ADD COLUMN status_reason varchar(500),
    ADD COLUMN office_location text NOT NULL DEFAULT 'UNKNOWN' CHECK (office_location IN ('IN_OFFICE','OUT_OF_OFFICE','UNKNOWN')),
    ADD COLUMN auto_closed_at timestamptz;
CREATE INDEX attendance_open_by_start ON attendance_shifts(started_at) WHERE ended_at IS NULL;

INSERT INTO app_modules(id,created_at,updated_at,version,code,name,description,system_module,active)
SELECT gen_random_uuid(),now(),now(),0,m.code,m.name,m.description,true,true
FROM (VALUES
  ('ATTENDANCE','Attendance','View your attendance or record your own clock actions.'),
  ('ATTENDANCE_REVIEW','Attendance Review','View employee reports and locations or change attendance status and office settings.'),
  ('EMPLOYEES','Employees','Access employee profiles, salary records, bank details and documents.'),
  ('EMPLOYEE_SELF','My Leave and Payroll','View your earnings and leave or submit a leave request.'),
  ('PAYROLL','Payroll','View payroll reports or record salary payments.'),
  ('TODOS','To-do','View, add and update assigned or personal to-dos.'),
  ('ASSIST','Assist','Open ticket support sessions.')
) m(code,name,description)
ON CONFLICT(code) DO NOTHING;

INSERT INTO role_module_grants(id,created_at,updated_at,version,role_id,module_id,can_read,can_create,can_update,can_delete)
SELECT gen_random_uuid(),now(),now(),0,r.id,m.id,true,true,m.code='TODOS',false
FROM app_roles r CROSS JOIN app_modules m
WHERE r.active AND m.code IN ('ATTENDANCE','EMPLOYEE_SELF','TODOS','ASSIST')
ON CONFLICT(role_id,module_id) DO NOTHING;
