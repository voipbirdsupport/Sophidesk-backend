INSERT INTO app_modules(id,created_at,updated_at,version,code,name,description,system_module,active)
VALUES(gen_random_uuid(),now(),now(),0,'AGENT_PERFORMANCE','Agent Performance',
       'View your own performance. Only Super Admins can compare all agents.',true,true);

-- Keep access for roles that could already read this report before it became a separate module.
INSERT INTO role_module_grants(id,created_at,updated_at,version,role_id,module_id,can_read,can_create,can_update,can_delete)
SELECT gen_random_uuid(),now(),now(),0,g.role_id,p.id,true,false,false,false
FROM role_module_grants g JOIN app_modules t ON t.id=g.module_id
JOIN app_modules p ON p.code='AGENT_PERFORMANCE'
WHERE t.code='TICKETS' AND t.active AND g.can_read
ON CONFLICT(role_id,module_id) DO NOTHING;
