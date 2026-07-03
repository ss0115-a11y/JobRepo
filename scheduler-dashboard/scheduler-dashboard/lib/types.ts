export type JobStatus =
  | "scheduled" | "queued" | "claimed" | "running"
  | "completed" | "failed" | "dead_letter" | "cancelled";

export interface QueueStats {
  id: string;
  name: string;
  concurrencyLimit: number;
  rateLimitPerSec: number | null;
  isPaused: boolean;
  queued: number;
  scheduled: number;
  inFlight: number;
  completed: number;
  failed: number;
  dlq: number;
}

export interface JobSummary {
  id: number;
  jobType: string;
  status: JobStatus;
  priority: number;
  attempts: number;
  maxAttempts: number;
  runAt: string;
  createdAt: string;
  lastError: string | null;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
}

export interface ExecutionRow {
  id: number;
  attemptNumber: number;
  status: "running" | "succeeded" | "failed" | "timed_out";
  startedAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  errorType: string | null;
  errorMessage: string | null;
  result: string | null;
}

export interface LogRow {
  id: number;
  ts: string;
  level: "debug" | "info" | "warn" | "error";
  message: string;
}

export interface WorkerRow {
  id: string;
  hostname: string;
  pid: number | null;
  status: string;
  concurrency: number;
  lastHeartbeatAt: string;
  alive: boolean;
}

export interface MetricsOverview {
  ts: string;
  jobsPerSec: number;
  queued: number;
  scheduled: number;
  inFlight: number;
  dlq: number;
  workersActive: number;
  workersDraining: number;
  capacity: number;
}

export type StreamEvent =
  | { type: "metrics"; data: MetricsOverview }
  | { type: "job_event"; data: { ts: string; jobId: number; queueId: string; jobType: string; event: "completed" | "retry_scheduled" | "dead_letter"; attempt: number; durationMs: number; error: string | null } }
  | { type: "heartbeat"; data: { ts: string; workerId: string; status: string; activeJobs: number } };
