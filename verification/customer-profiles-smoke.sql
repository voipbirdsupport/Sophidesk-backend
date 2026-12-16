-- Run on a disposable migrated PostgreSQL database. The test transaction is rolled back.
BEGIN;
DO $$
DECLARE d uuid:=gen_random_uuid(); other_d uuid:=gen_random_uuid(); p uuid:=gen_random_uuid(); q uuid:=gen_random_uuid(); found uuid;
BEGIN
 INSERT INTO departments(id,created_at,updated_at,version,code,name,active) VALUES
 (d,now(),now(),0,'TEST_'||replace(d::text,'-',''),'Test profile department',true),
 (other_d,now(),now(),0,'TEST_'||replace(other_d::text,'-',''),'Other test department',true);
 INSERT INTO customer_profiles(id,department_id,name,email,phone1,phone2,whatsapp1,whatsapp2) VALUES
 (p,d,'Test','test@example.com','+971501234567','+971501234568','+971501234569','+971501234570'),
 (q,other_d,'Other','test@example.com','+971501234567',NULL,NULL,NULL);
 INSERT INTO customer_identifiers(department_id,customer_id,kind,value)
 SELECT DISTINCT cp.department_id,cp.id,x.kind,x.value FROM customer_profiles cp
 CROSS JOIN LATERAL (VALUES ('PHONE',cp.phone1),('PHONE',cp.phone2),('PHONE',cp.whatsapp1),('PHONE',cp.whatsapp2),('EMAIL',cp.email)) x(kind,value)
 WHERE cp.id IN (p,q) AND x.value IS NOT NULL;
 IF (SELECT count(*) FROM customer_identifiers WHERE customer_id=p)<>5 THEN RAISE EXCEPTION 'Five aliases expected'; END IF;
 SELECT customer_id INTO found FROM customer_identifiers WHERE department_id=d AND kind='PHONE' AND value='+971501234570';
 IF found IS DISTINCT FROM p THEN RAISE EXCEPTION 'WhatsApp alias not resolved'; END IF;
 SELECT customer_id INTO found FROM customer_identifiers WHERE department_id=other_d AND kind='PHONE' AND value='+971501234567';
 IF found IS DISTINCT FROM q THEN RAISE EXCEPTION 'Department isolation failed'; END IF;
 BEGIN
  INSERT INTO customer_identifiers(department_id,customer_id,kind,value) VALUES(d,p,'PHONE','+971501234567');
  RAISE EXCEPTION 'Duplicate identifier not rejected';
 EXCEPTION WHEN unique_violation THEN NULL;
 END;
 BEGIN
  INSERT INTO customer_identifiers(department_id,customer_id,kind,value) VALUES(d,q,'PHONE','+971501234571');
  RAISE EXCEPTION 'Cross-department FK not rejected';
 EXCEPTION WHEN foreign_key_violation THEN NULL;
 END;
END $$;
ROLLBACK;
