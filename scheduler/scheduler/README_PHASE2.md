# Distributed Job Scheduler — Backend (Phase 2a)

Java 21 · Spring Boot 3.3 · PostgreSQL. This module is the **worker/concurrency
engine + job-creation API**, built as a runnable vertical slice:

> create a job over REST → a worker atomically claims it → executes it →
> retries with backoff on failure → dead-letters on exhaustion, with
> lease-based crash recovery and a distributed-lock-guarded reaper/promoter.

## Why the design looks like this (interview cheat-sheet)

- **The queue *is* the `jobs` table.** Claiming uses one statement:
  `SELECT ... FOR UPDATE SKIP LOCKED` inside a CTE that an `UPDATE ... RETURNING`
  consumes. Concurrent workers lock **disjoint** rows instead of colliding, so
  no job is ever handed out twice — with no Redis, no broker, one source of truth.
  See `JobClaimRepository.claim`.
- **Crash recovery via leases.** A claim sets `lease_expires_at = now() + lease`.
  The worker renews it on every heartbeat. If the worker dies, the lease lapses
  and the **Reaper** requeues the job. Delivery is therefore *at-least-once*;
  handlers must be idempotent (the `idempotency_key` on submit makes creation
  effectively-once).
- **Backoff.** fixed / linear / exponential, capped, with equal-jitter to avoid
  a thundering herd. See `BackoffCalculator`.
- **Distributed locking (bonus).** The Reaper/Promoter sweeps run under
  `pg_try_advisory_xact_lock`, so in a multi-instance deployment exactly one
  node sweeps per tick. See `AdvisoryLock`.
- **Graceful shutdown.** On `SIGTERM` the worker stops claiming, drains in-flight
  jobs within a grace window, then deregisters. Anything not finished in time is
  safe — its lease expires and the Reaper picks it up.

## Run the tests

```bash
mvn test
```

- `BackoffCalculatorTest` — pure unit, no dependencies.
- `JobClaimConcurrencyTest` — **requires Docker** (Testcontainers spins up real
  PostgreSQL 16). This is the proof that 8 threads hammering `claim()` over 500
  jobs never double-claim a single one, plus reaper/promoter checks.

## Run the app

```bash
# 1. Postgres
docker run --name sched-pg -e POSTGRES_USER=scheduler -e POSTGRES_PASSWORD=scheduler \
  -e POSTGRES_DB=scheduler -p 5432:5432 -d postgres:16-alpine

# 2. App (Flyway applies db/migration/V1__init.sql on boot)
mvn spring-boot:run
```

### Seed a project + queue (no management API yet — that's Phase 2b)

```sql
WITH o AS (INSERT INTO organizations(name,slug) VALUES('Demo','demo') RETURNING id),
     p AS (INSERT INTO projects(organization_id,name) SELECT id,'Default' FROM o RETURNING id)
INSERT INTO queues(project_id,name,concurrency_limit)
SELECT id,'emails',5 FROM p RETURNING id;   -- note the queue id
```

### Exercise the slice

```bash
Q=<queue-id-from-above>

# immediate job
curl -sX POST localhost:8080/api/v1/queues/$Q/jobs \
  -H 'Content-Type: application/json' \
  -d '{"jobType":"echo","payload":{"hello":"world"}}'

# delayed job (runs in 30s)
curl -sX POST localhost:8080/api/v1/queues/$Q/jobs \
  -H 'Content-Type: application/json' \
  -d '{"jobType":"echo","payload":{"x":1},"delaySeconds":30}'

# batch
curl -sX POST localhost:8080/api/v1/queues/$Q/jobs/batch \
  -H 'Content-Type: application/json' \
  -d '{"jobs":[{"jobType":"echo","payload":{"i":1}},{"jobType":"echo","payload":{"i":2}}]}'

# list + inspect
curl -s "localhost:8080/api/v1/queues/$Q/jobs?status=completed&page=0&size=20"
curl -s localhost:8080/api/v1/jobs/1
```

Register a handler by adding a `@Component implements JobHandler` with a unique
`type()` (see `EchoJobHandler`). It auto-registers.

## Endpoints in this phase

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/queues/{queueId}/jobs` | create immediate / delayed / scheduled one-off |
| POST | `/api/v1/queues/{queueId}/jobs/batch` | create many atomically |
| GET  | `/api/v1/queues/{queueId}/jobs?status=&page=&size=` | list + filter + paginate |
| GET  | `/api/v1/jobs/{id}` | job detail |
| POST | `/api/v1/jobs/{id}/cancel` | cancel a not-yet-running job |

## Not in this phase (next up)

- **Phase 2b:** JWT auth + RBAC; recurring/cron jobs (materialize `scheduled_jobs`
  via Spring `CronExpression`); CRUD for orgs/projects/queues/retry-policies;
  DLQ list + replay; per-queue token-bucket rate limiting.
- **Phase 3:** React dashboard (queue health, worker liveness, job explorer,
  execution logs, metrics) + WebSocket live updates.

## Known trade-offs (called out honestly)

- `max_attempts` is snapshotted onto the job (freezes the retry boundary);
  backoff params are read live from the policy at failure time. A fully-frozen
  policy would snapshot all of them — noted in `design-decisions.md`.
- When a worker is reaped mid-run, its `job_executions` row stays `running`.
  A follow-up sweep could mark it `timed_out`; not yet implemented.
