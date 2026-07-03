-- ============================================================================
-- Distributed Job Scheduler — Relational Schema (PostgreSQL 15+)
-- ============================================================================
-- Design notes are inline. Rationale for the big decisions lives in
-- docs/design-decisions.md. Two ID conventions are used deliberately:
--   * Control-plane tables (orgs, users, projects, queues, workers) use UUID.
--     They are low-volume, often exposed in URLs/API keys, and benefit from
--     being non-guessable.
--   * Hot high-volume tables (jobs, job_executions, job_logs, heartbeats) use
--     bigint identity. Sequential keys keep the B-tree dense and the hot
--     claim index small, which matters when the jobs table churns millions of
--     rows/day. (UUIDv7 would be an acceptable alternative — time-ordered.)
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS "pgcrypto";  -- gen_random_uuid()
CREATE EXTENSION IF NOT EXISTS "citext";    -- case-insensitive email

-- ---------------------------------------------------------------------------
-- Enumerated types. Native enums document intent and are compact on disk.
-- Trade-off: adding a value needs ALTER TYPE (cheap) but removing/reordering
-- is painful. For values we expect to stay stable, this is the right call.
-- ---------------------------------------------------------------------------
CREATE TYPE org_role         AS ENUM ('owner', 'admin', 'member', 'viewer');
CREATE TYPE retry_strategy   AS ENUM ('fixed', 'linear', 'exponential');
CREATE TYPE job_status       AS ENUM ('scheduled','queued','claimed','running',
                                      'completed','failed','dead_letter','cancelled');
CREATE TYPE execution_status AS ENUM ('running','succeeded','failed','timed_out');
CREATE TYPE worker_status    AS ENUM ('starting','active','draining','dead');
CREATE TYPE log_level        AS ENUM ('debug','info','warn','error');
CREATE TYPE schedule_kind    AS ENUM ('one_off','recurring');

-- Reusable updated_at trigger.
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger AS $$
BEGIN NEW.updated_at = now(); RETURN NEW; END;
$$ LANGUAGE plpgsql;

-- ===========================================================================
-- CONTROL PLANE
-- ===========================================================================

CREATE TABLE organizations (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name       text        NOT NULL,
    slug       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT organizations_slug_key UNIQUE (slug)
);
CREATE TRIGGER trg_orgs_updated BEFORE UPDATE ON organizations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email         citext      NOT NULL,
    password_hash text        NOT NULL,          -- argon2id / bcrypt; never plaintext
    full_name     text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT users_email_key UNIQUE (email)     -- citext -> case-insensitive
);
CREATE TRIGGER trg_users_updated BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- RBAC: a user belongs to many orgs with a role in each (bonus: role-based access).
CREATE TABLE organization_members (
    organization_id uuid     NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id         uuid     NOT NULL REFERENCES users(id)         ON DELETE CASCADE,
    role            org_role NOT NULL DEFAULT 'member',
    created_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (organization_id, user_id)
);
CREATE INDEX idx_org_members_user ON organization_members(user_id);

CREATE TABLE projects (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id uuid NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    name            text NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT projects_org_name_key UNIQUE (organization_id, name)
);
CREATE TRIGGER trg_projects_updated BEFORE UPDATE ON projects
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Programmatic auth for job submission. Store only a hash; show a short prefix.
CREATE TABLE api_keys (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id uuid NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    key_hash   text NOT NULL,               -- sha256 of the raw key
    prefix     text NOT NULL,               -- e.g. "cid_live_a1b2" for UI display
    created_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz,
    CONSTRAINT api_keys_hash_key UNIQUE (key_hash)
);
CREATE INDEX idx_api_keys_project ON api_keys(project_id) WHERE revoked_at IS NULL;

-- Named, reusable retry configuration. Referenced by queues (default) and
-- optionally overridden per scheduled job.
CREATE TABLE retry_policies (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id        uuid NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name              text NOT NULL,
    strategy          retry_strategy NOT NULL DEFAULT 'exponential',
    max_attempts      int  NOT NULL DEFAULT 3   CHECK (max_attempts >= 1),
    base_delay_sec    int  NOT NULL DEFAULT 10  CHECK (base_delay_sec >= 0),
    max_delay_sec     int  NOT NULL DEFAULT 3600 CHECK (max_delay_sec >= 0),
    backoff_multiplier numeric(5,2) NOT NULL DEFAULT 2.0 CHECK (backoff_multiplier >= 1),
    jitter            boolean NOT NULL DEFAULT true,   -- avoid thundering-herd retries
    created_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT retry_policies_project_name_key UNIQUE (project_id, name)
);

CREATE TABLE queues (
    id                     uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id             uuid NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name                   text NOT NULL,
    concurrency_limit      int  NOT NULL DEFAULT 10 CHECK (concurrency_limit >= 0),
    rate_limit_per_sec     int  CHECK (rate_limit_per_sec IS NULL OR rate_limit_per_sec > 0),
    default_retry_policy_id uuid REFERENCES retry_policies(id) ON DELETE SET NULL,
    is_paused              boolean NOT NULL DEFAULT false,
    created_at             timestamptz NOT NULL DEFAULT now(),
    updated_at             timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT queues_project_name_key UNIQUE (project_id, name)
);
CREATE TRIGGER trg_queues_updated BEFORE UPDATE ON queues
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE workers (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    hostname          text NOT NULL,
    pid               int,
    status            worker_status NOT NULL DEFAULT 'starting',
    concurrency       int  NOT NULL DEFAULT 1 CHECK (concurrency >= 1),
    last_heartbeat_at timestamptz NOT NULL DEFAULT now(),
    registered_at     timestamptz NOT NULL DEFAULT now(),
    metadata          jsonb NOT NULL DEFAULT '{}'  -- version, region (for sharding), etc.
);
-- Liveness scan: find workers that stopped heartbeating.
CREATE INDEX idx_workers_liveness ON workers(status, last_heartbeat_at);

-- ===========================================================================
-- SCHEDULING TEMPLATES  (recurring/cron and delayed one-offs spawn Jobs)
-- ===========================================================================
CREATE TABLE scheduled_jobs (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    queue_id        uuid NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    name            text NOT NULL,
    job_type        text NOT NULL,
    payload         jsonb NOT NULL DEFAULT '{}',
    kind            schedule_kind NOT NULL,
    cron_expression text,                     -- required when kind = 'recurring'
    timezone        text NOT NULL DEFAULT 'UTC',
    retry_policy_id uuid REFERENCES retry_policies(id) ON DELETE SET NULL,
    next_run_at     timestamptz NOT NULL,
    last_run_at     timestamptz,
    is_active       boolean NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT scheduled_cron_present
        CHECK (kind <> 'recurring' OR cron_expression IS NOT NULL)
);
CREATE TRIGGER trg_sched_updated BEFORE UPDATE ON scheduled_jobs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
-- The scheduler scans only active schedules that are due.
CREATE INDEX idx_scheduled_due ON scheduled_jobs(next_run_at) WHERE is_active;

-- ===========================================================================
-- HOT PATH: JOBS  (this is the table workers contend over)
-- ===========================================================================
CREATE TABLE jobs (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    queue_id         uuid NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    scheduled_job_id uuid REFERENCES scheduled_jobs(id) ON DELETE SET NULL,
    idempotency_key  text,                    -- caller-supplied dedupe key
    job_type         text NOT NULL,
    payload          jsonb NOT NULL DEFAULT '{}',
    priority         int  NOT NULL DEFAULT 0, -- higher = claimed first
    status           job_status NOT NULL DEFAULT 'queued',

    -- Retry bookkeeping. max_attempts is SNAPSHOTTED from the policy at insert
    -- time so that editing a policy never changes semantics of in-flight jobs.
    retry_policy_id  uuid REFERENCES retry_policies(id) ON DELETE SET NULL,
    max_attempts     int  NOT NULL DEFAULT 3 CHECK (max_attempts >= 1),
    attempts         int  NOT NULL DEFAULT 0 CHECK (attempts >= 0),

    run_at           timestamptz NOT NULL DEFAULT now(),  -- eligibility time
    claimed_by       uuid REFERENCES workers(id) ON DELETE SET NULL,
    claimed_at       timestamptz,
    lease_expires_at timestamptz,             -- visibility timeout for crash recovery
    last_error       text,

    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),

    -- Idempotent submission: same key in the same queue collapses to one job.
    CONSTRAINT jobs_idem_key UNIQUE (queue_id, idempotency_key)
);
CREATE TRIGGER trg_jobs_updated BEFORE UPDATE ON jobs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- *** The single most important index in the system. ***
-- The claim query filters status='queued' AND run_at<=now(), ordered by
-- priority DESC, run_at ASC. A PARTIAL index keeps only claimable rows, so it
-- stays tiny (kilobytes) even with millions of completed jobs in the table.
CREATE INDEX idx_jobs_claim ON jobs (queue_id, priority DESC, run_at, id)
    WHERE status = 'queued';

-- Promoter scan: scheduled -> queued once run_at passes.
CREATE INDEX idx_jobs_scheduled_due ON jobs (run_at)
    WHERE status = 'scheduled';

-- Reaper scan: reclaim jobs whose lease expired (dead worker).
CREATE INDEX idx_jobs_lease ON jobs (lease_expires_at)
    WHERE status IN ('claimed','running');

-- Dashboard filtering (job explorer): recent jobs per queue by status.
CREATE INDEX idx_jobs_queue_status_created ON jobs (queue_id, status, created_at DESC);

-- ===========================================================================
-- EXECUTION HISTORY  (one row per attempt — full audit trail)
-- ===========================================================================
CREATE TABLE job_executions (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id        bigint NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    worker_id     uuid REFERENCES workers(id) ON DELETE SET NULL,
    attempt_number int  NOT NULL CHECK (attempt_number >= 1),
    status        execution_status NOT NULL DEFAULT 'running',
    started_at    timestamptz NOT NULL DEFAULT now(),
    finished_at   timestamptz,
    duration_ms   int,                        -- set on finish; enables metrics
    error_type    text,
    error_message text,
    result        jsonb,
    CONSTRAINT job_executions_attempt_key UNIQUE (job_id, attempt_number)
);
CREATE INDEX idx_executions_job    ON job_executions(job_id);
CREATE INDEX idx_executions_worker ON job_executions(worker_id, started_at DESC);
CREATE INDEX idx_executions_time   ON job_executions(started_at DESC);

-- Structured, queryable log lines. High volume: partition by time in prod.
CREATE TABLE job_logs (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_execution_id bigint NOT NULL REFERENCES job_executions(id) ON DELETE CASCADE,
    job_id           bigint NOT NULL REFERENCES jobs(id) ON DELETE CASCADE, -- denorm for direct filtering
    ts               timestamptz NOT NULL DEFAULT now(),
    level            log_level NOT NULL DEFAULT 'info',
    message          text NOT NULL,
    context          jsonb
);
CREATE INDEX idx_logs_execution ON job_logs(job_execution_id, ts);
CREATE INDEX idx_logs_job       ON job_logs(job_id, ts);

-- Worker heartbeat time-series (liveness on the worker row; history here).
CREATE TABLE worker_heartbeats (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    worker_id   uuid NOT NULL REFERENCES workers(id) ON DELETE CASCADE,
    ts          timestamptz NOT NULL DEFAULT now(),
    active_jobs int NOT NULL DEFAULT 0,
    cpu_pct     numeric(5,2),
    mem_pct     numeric(5,2)
);
CREATE INDEX idx_heartbeats_worker ON worker_heartbeats(worker_id, ts DESC);

-- ===========================================================================
-- DEAD LETTER QUEUE  (permanent failures — survives job deletion)
-- ===========================================================================
CREATE TABLE dead_letter_queue (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id           bigint REFERENCES jobs(id) ON DELETE SET NULL, -- keep DLQ even if job purged
    queue_id         uuid NOT NULL REFERENCES queues(id) ON DELETE CASCADE,
    payload_snapshot jsonb NOT NULL,          -- inspect/replay without the live job
    total_attempts   int  NOT NULL,
    final_error      text,
    moved_at         timestamptz NOT NULL DEFAULT now(),
    replayed_at      timestamptz,
    replayed_job_id  bigint REFERENCES jobs(id) ON DELETE SET NULL
);
CREATE INDEX idx_dlq_queue ON dead_letter_queue(queue_id, moved_at DESC);

-- ===========================================================================
-- BONUS: WORKFLOW DEPENDENCIES  (a job runs only after its parents complete)
-- ===========================================================================
CREATE TABLE job_dependencies (
    job_id        bigint NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,  -- the dependent
    depends_on_id bigint NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,  -- must finish first
    PRIMARY KEY (job_id, depends_on_id),
    CONSTRAINT no_self_dependency CHECK (job_id <> depends_on_id)
);
CREATE INDEX idx_job_deps_parent ON job_dependencies(depends_on_id);
