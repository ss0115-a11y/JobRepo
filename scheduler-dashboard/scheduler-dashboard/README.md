# Dispatch/Control — Scheduler Dashboard (Phase 3)

Next.js 14 (App Router) · TypeScript · Tailwind CSS. A live control plane for
the Java backend: health ribbon, queue controller, job explorer with execution
logs, and a WebSocket-fed event stream.

## Run

```bash
cp .env.local.example .env.local   # defaults target localhost:8080
npm install
npm run dev                        # http://localhost:3000
```

Backend must be running (`mvn spring-boot:run` in ../scheduler) with at least
one queue seeded — see the backend README for the seed SQL.

## Font note

Headings use **Norwester** (free font by Jamie Wilson — not on Google Fonts).
Drop `norwester.woff2` into `public/fonts/` to activate it; **Oswald** loads
automatically as the fallback, so nothing breaks without it.

## Data flow (interview talking points)

- **One WebSocket, no dashboard polling.** `useMetricsSocket` opens a single
  socket to `/ws/metrics`. The backend pushes three message types:
  `metrics` (2s gauge snapshot → health ribbon), `job_event` (the instant an
  attempt completes/retries/dead-letters → stream terminal + debounced explorer
  refresh), `heartbeat` (worker liveness → stream terminal).
- **Reconnect with capped exponential backoff** (0.5s → 15s). While the socket
  is down, the ribbon degrades to a 5s REST poll of `/metrics/overview`, then
  hands back to the socket when it recovers.
- **Explorer refresh is event-driven**: WS `job_event`s debounce (800ms) into
  one refetch instead of hammering the API during bursts.
- **Queue controls are optimistic-free by design** — pause/resume/concurrency
  PATCH then refetch, because the source of truth is the DB the workers read.
  Pause stops *new claims* on the next poll tick; it never kills in-flight jobs.

## Structure

```
app/page.tsx            — composition
components/
  HealthRibbon.tsx      — live gauges + utilization bar
  QueueController.tsx   — pause/resume, concurrency cap editor
  JobExplorer.tsx       — filters (Queued/Running/Completed/Failed/DLQ),
                          pagination, cancel, row → drawer
  ExecutionDrawer.tsx   — per-attempt history + persisted job_logs
  StreamTerminal.tsx    — the live tape (signature element)
lib/
  api.ts                — typed REST client
  useMetricsSocket.ts   — reconnecting WS hook, ring buffer
  types.ts              — mirrors backend DTOs
```

## Demo script (2 minutes)

```bash
Q=<queue-id>
# fire 30 flaky jobs — watch retries and DLQ land live in the terminal
curl -sX POST localhost:8080/api/v1/queues/$Q/jobs/batch -H 'Content-Type: application/json' \
  -d "{\"jobs\":$(python3 -c 'import json;print(json.dumps([{"jobType":"flaky","payload":{"failRate":0.6,"workMs":300}}]*30))')}"
```
Then pause the queue mid-burst from the controller — claims stop, in-flight
finish. Resume, and the depth drains. That's the whole system visible at once.
