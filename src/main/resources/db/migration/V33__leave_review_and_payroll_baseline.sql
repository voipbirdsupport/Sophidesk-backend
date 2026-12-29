INSERT INTO app_modules(id,created_at,updated_at,version,code,name,description,system_module,active)
VALUES(gen_random_uuid(),now(),now(),0,'LEAVE_REVIEW','Leave Review',
       'Read and review employee leave requests and receive pending leave alerts.',true,true)
ON CONFLICT(code) DO NOTHING;

ALTER TABLE employee_payroll ADD COLUMN base_amount numeric(16,2) CHECK (base_amount>=0);
