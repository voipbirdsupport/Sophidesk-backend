CREATE TABLE app_modules (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 code varchar(50) NOT NULL UNIQUE CHECK(code ~ '^[A-Z][A-Z0-9_]{1,49}$'), name varchar(100) NOT NULL,
 description varchar(500), system_module boolean NOT NULL, active boolean NOT NULL
);
CREATE TABLE app_roles (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 code varchar(50) NOT NULL UNIQUE CHECK(code ~ '^[A-Z][A-Z0-9_]{1,49}$' AND code <> 'SUPER_ADMIN'), name varchar(100) NOT NULL,
 description varchar(500), active boolean NOT NULL
);
CREATE TABLE departments (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 code varchar(50) NOT NULL UNIQUE CHECK(code ~ '^[A-Z][A-Z0-9_]{1,49}$'), name varchar(120) NOT NULL,
 description varchar(500), active boolean NOT NULL
);
CREATE TABLE app_users (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 username varchar(80) NOT NULL UNIQUE CHECK(username ~ '^[a-z0-9][a-z0-9._-]{2,79}$'),
 email varchar(254) NOT NULL UNIQUE CHECK(email=lower(email)), display_name varchar(150) NOT NULL,
 password_hash varchar(100) NOT NULL, extension varchar(8) UNIQUE CHECK(extension ~ '^[0-9]{3,8}$'),
 active boolean NOT NULL, system_admin boolean NOT NULL, token_version bigint NOT NULL CHECK(token_version>=0), deleted_at timestamptz,
 CHECK(deleted_at IS NULL OR NOT active), CHECK(NOT system_admin OR (active AND deleted_at IS NULL))
);
CREATE TABLE role_module_grants (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 role_id uuid NOT NULL REFERENCES app_roles(id) ON DELETE CASCADE,
 module_id uuid NOT NULL REFERENCES app_modules(id),
 can_read boolean NOT NULL, can_create boolean NOT NULL, can_update boolean NOT NULL, can_delete boolean NOT NULL,
 UNIQUE(role_id,module_id), CHECK(can_read OR can_create OR can_update OR can_delete),
 CHECK(can_read OR NOT (can_create OR can_update OR can_delete))
);
CREATE INDEX idx_grants_module ON role_module_grants(module_id);
CREATE TABLE user_roles (user_id uuid NOT NULL REFERENCES app_users(id), role_id uuid NOT NULL REFERENCES app_roles(id), PRIMARY KEY(user_id,role_id));
CREATE INDEX idx_user_roles_role ON user_roles(role_id);
CREATE TABLE user_departments (user_id uuid NOT NULL REFERENCES app_users(id), department_id uuid NOT NULL REFERENCES departments(id), PRIMARY KEY(user_id,department_id));
CREATE INDEX idx_user_departments_department ON user_departments(department_id);
CREATE TABLE auth_sessions (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 user_id uuid NOT NULL REFERENCES app_users(id), token_version bigint NOT NULL, expires_at timestamptz NOT NULL, revoked_at timestamptz
);
CREATE INDEX idx_auth_sessions_user ON auth_sessions(user_id);
CREATE INDEX idx_auth_sessions_expiry ON auth_sessions(expires_at);
CREATE TABLE refresh_tokens (
 id uuid PRIMARY KEY, created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, version bigint NOT NULL,
 session_id uuid NOT NULL REFERENCES auth_sessions(id) ON DELETE CASCADE, token_hash varchar(64) NOT NULL UNIQUE, used_at timestamptz
);
CREATE INDEX idx_refresh_session ON refresh_tokens(session_id);
CREATE TABLE auth_rate_limits (bucket varchar(80) NOT NULL, window_start timestamptz NOT NULL, hits integer NOT NULL, PRIMARY KEY(bucket,window_start));
CREATE INDEX idx_rate_window ON auth_rate_limits(window_start);
CREATE TABLE audit_events (
 id uuid PRIMARY KEY, actor_id uuid REFERENCES app_users(id), action varchar(80) NOT NULL,
 entity_type varchar(50) NOT NULL, entity_id uuid, occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_time ON audit_events(occurred_at DESC);
CREATE INDEX idx_audit_actor ON audit_events(actor_id);
INSERT INTO app_modules(id,created_at,updated_at,version,code,name,system_module,active)
SELECT gen_random_uuid(),now(),now(),0,code,name,true,true FROM (VALUES
 ('USERS','User management'),('ROLES','Role management'),('MODULES','Module management'),
 ('DEPARTMENTS','Department management'),('TICKETS','Tickets'),('TASKS','Tasks'),
 ('SALES_PIPELINE','Sales pipeline'),('INTEGRATIONS','Integration settings'),('AUDIT','Audit logs')
) AS m(code,name);
