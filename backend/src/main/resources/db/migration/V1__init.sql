CREATE TABLE app_user (
  id uuid PRIMARY KEY, email varchar(254) NOT NULL UNIQUE CHECK (email = lower(trim(email))),
  display_name varchar(160) NOT NULL CHECK (trim(display_name) <> ''),
  password_hash varchar(100) NOT NULL, enabled boolean NOT NULL DEFAULT true,
  password_change_required boolean NOT NULL DEFAULT true,
  failed_login_attempts integer NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
  locked_until timestamptz, created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE TABLE app_user_role (
  user_id uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  role varchar(32) NOT NULL CHECK (role IN ('VIEWER','TECHNICIAN','ADMIN')),
  PRIMARY KEY (user_id,role)
);
CREATE TABLE refresh_session (
  id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  token_hash varchar(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
  expires_at timestamptz NOT NULL, revoked_at timestamptz,
  replaced_by uuid REFERENCES refresh_session DEFERRABLE INITIALLY DEFERRED,
  user_agent varchar(500), ip_address varchar(64), created_at timestamptz NOT NULL DEFAULT now(),
  last_used_at timestamptz, CHECK (expires_at > created_at)
);
CREATE INDEX idx_refresh_user ON refresh_session(user_id);
CREATE INDEX idx_refresh_expires ON refresh_session(expires_at);

CREATE TABLE client (
  id uuid PRIMARY KEY, full_name varchar(150) NOT NULL
    CHECK (full_name ~ '^[A-Za-zА-Яа-яЁё-]{2,}( [A-Za-zА-Яа-яЁё-]{2,}){2}$'),
  phone varchar(12) NOT NULL UNIQUE CHECK (phone ~ '^[+]79[0-9]{9}$'),
  email varchar(100) UNIQUE CHECK (email = lower(email) AND
    email ~ '^[a-z0-9._%+-]+@(mail[.]ru|yandex[.]ru|gmail[.]com|ya[.]ru|bk[.]ru)$'),
  email_confirmed boolean NOT NULL DEFAULT false CHECK (NOT email_confirmed OR email IS NOT NULL),
  active boolean NOT NULL DEFAULT true, created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE INDEX idx_client_directory ON client(active,full_name,id);

CREATE TABLE repair_request (
  id uuid PRIMARY KEY, external_id varchar(32) NOT NULL UNIQUE
    CHECK (external_id ~ '^REQ-[0-9]{4}-[0-9]{4,}$'),
  client_id uuid NOT NULL REFERENCES client,
  device_type varchar(50) NOT NULL CHECK (trim(device_type) <> ''),
  problem_description varchar(1000) NOT NULL CHECK (trim(problem_description) <> ''),
  status varchar(20) NOT NULL DEFAULT 'NEW'
    CHECK (status IN ('NEW','DIAGNOSTICS','IN_PROGRESS','WAITING_PARTS','DONE','CANCELLED')),
  priority varchar(20) NOT NULL DEFAULT 'NORMAL' CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT')),
  cost numeric(10,2) NOT NULL DEFAULT 0 CHECK (cost >= 0),
  warranty_repair boolean NOT NULL DEFAULT false,
  risk_level varchar(20) NOT NULL CHECK (risk_level IN ('NOT_APPLICABLE','LOW','MEDIUM','HIGH','CRITICAL')),
  completed_at timestamptz, archived boolean NOT NULL DEFAULT false,
  archived_at timestamptz, archived_by uuid REFERENCES app_user,
  created_by uuid REFERENCES app_user, updated_by uuid REFERENCES app_user,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
  CHECK ((status = 'DONE') = (completed_at IS NOT NULL)),
  CHECK ((status IN ('DONE','CANCELLED')) = (risk_level = 'NOT_APPLICABLE')),
  CHECK ((archived AND archived_at IS NOT NULL AND archived_by IS NOT NULL) OR
         (NOT archived AND archived_at IS NULL AND archived_by IS NULL))
);
CREATE INDEX idx_request_client ON repair_request(client_id);
CREATE INDEX idx_request_status ON repair_request(status);
CREATE INDEX idx_request_page ON repair_request(archived,created_at DESC,id);
CREATE INDEX idx_request_risk ON repair_request(risk_level);
CREATE INDEX idx_request_cost ON repair_request(cost);

CREATE TABLE request_tag (
  request_id uuid NOT NULL REFERENCES repair_request ON DELETE CASCADE,
  tag varchar(50) NOT NULL CHECK (trim(tag) <> ''), PRIMARY KEY (request_id,tag)
);
CREATE INDEX idx_tag_value ON request_tag(tag,request_id);
CREATE TABLE request_note (
  id uuid PRIMARY KEY, request_id uuid NOT NULL REFERENCES repair_request ON DELETE CASCADE,
  author_id uuid NOT NULL REFERENCES app_user, body varchar(4000) NOT NULL CHECK (trim(body) <> ''),
  pinned boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE INDEX idx_note_order ON request_note(request_id,pinned DESC,created_at DESC,id);

CREATE TABLE audit_event (
  id uuid PRIMARY KEY, actor_id uuid, actor_email varchar(254), event_type varchar(80) NOT NULL,
  entity_type varchar(80), entity_id uuid, summary varchar(1000) NOT NULL,
  correlation_id varchar(100) NOT NULL, ip_address varchar(64), user_agent varchar(500),
  occurred_at timestamptz NOT NULL DEFAULT now(), details_json text
);
CREATE INDEX idx_audit_time ON audit_event(occurred_at DESC,id);
CREATE INDEX idx_audit_actor ON audit_event(actor_email);
CREATE INDEX idx_audit_entity ON audit_event(entity_type,entity_id);
CREATE INDEX idx_audit_correlation ON audit_event(correlation_id);
