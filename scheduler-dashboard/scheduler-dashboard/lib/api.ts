import type {
  ExecutionRow, JobSummary, LogRow, MetricsOverview,
  PageResponse, QueueStats, WorkerRow,
} from "./types";

const BASE = process.env.NEXT_PUBLIC_API_BASE ?? "http://localhost:8080/api/v1";

class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

async function req<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    ...init,
    headers: { "Content-Type": "application/json", ...init?.headers },
    cache: "no-store",
  });
  if (!res.ok) {
    let msg = res.statusText;
    try { msg = (await res.json()).message ?? msg; } catch { /* keep statusText */ }
    throw new ApiError(res.status, msg);
  }
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

export const api = {
  overview: () => req<MetricsOverview>("/metrics/overview"),
  queues: () => req<QueueStats[]>("/queues"),
  pauseQueue: (id: string) => req<void>(`/queues/${id}/pause`, { method: "POST" }),
  resumeQueue: (id: string) => req<void>(`/queues/${id}/resume`, { method: "POST" }),
  setConcurrency: (id: string, concurrencyLimit: number) =>
    req<void>(`/queues/${id}/concurrency`, {
      method: "PATCH",
      body: JSON.stringify({ concurrencyLimit }),
    }),
  jobs: (queueId: string, status: string | null, page: number, size: number) => {
    const q = new URLSearchParams({ page: String(page), size: String(size) });
    if (status) q.set("status", status);
    return req<PageResponse<JobSummary>>(`/queues/${queueId}/jobs?${q}`);
  },
  cancelJob: (id: number) => req<void>(`/jobs/${id}/cancel`, { method: "POST" }),
  executions: (jobId: number) => req<ExecutionRow[]>(`/jobs/${jobId}/executions`),
  logs: (executionId: number) => req<LogRow[]>(`/executions/${executionId}/logs`),
  workers: () => req<WorkerRow[]>("/workers"),
};
