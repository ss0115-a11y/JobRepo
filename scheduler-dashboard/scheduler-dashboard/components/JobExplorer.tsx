"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { api } from "@/lib/api";
import type { JobStatus, JobSummary, PageResponse, QueueStats } from "@/lib/types";
import { ExecutionDrawer } from "./ExecutionDrawer";
import { StatusBadge } from "./StatusBadge";

const FILTERS: { label: string; value: JobStatus | null }[] = [
  { label: "All", value: null },
  { label: "Queued", value: "queued" },
  { label: "Running", value: "running" },
  { label: "Completed", value: "completed" },
  { label: "Failed", value: "failed" },
  { label: "DLQ", value: "dead_letter" },
];

const PAGE_SIZE = 15;

interface Props {
  queues: QueueStats[];
  jobEventTick: number; // WS-driven: bump means something finished/retried
}

export function JobExplorer({ queues, jobEventTick }: Props) {
  const [queueId, setQueueId] = useState<string | null>(null);
  const [filter, setFilter] = useState<JobStatus | null>(null);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<JobSummary> | null>(null);
  const [selected, setSelected] = useState<JobSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const debounce = useRef<ReturnType<typeof setTimeout> | null>(null);

  // default to the first queue once loaded
  useEffect(() => {
    if (!queueId && queues.length > 0) setQueueId(queues[0].id);
  }, [queues, queueId]);

  const load = useCallback(() => {
    if (!queueId) return;
    api.jobs(queueId, filter, page, PAGE_SIZE)
      .then((d) => { setData(d); setError(null); })
      .catch((e) => setError(e.message));
  }, [queueId, filter, page]);

  useEffect(load, [load]);

  // live refresh: WS job events debounce into one refetch
  useEffect(() => {
    if (jobEventTick === 0) return;
    if (debounce.current) clearTimeout(debounce.current);
    debounce.current = setTimeout(load, 800);
    return () => { if (debounce.current) clearTimeout(debounce.current); };
  }, [jobEventTick, load]);

  const totalPages = data ? Math.max(1, Math.ceil(data.total / PAGE_SIZE)) : 1;

  const cancel = async (id: number) => {
    try {
      await api.cancelJob(id);
      load();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Cancel failed");
    }
  };

  return (
    <section aria-label="Job explorer" className="rounded-lg border border-line bg-panel">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-line px-4 py-3">
        <h2 className="font-display text-sm uppercase tracking-grand text-pulse">Job explorer</h2>
        <select
          aria-label="Queue"
          value={queueId ?? ""}
          onChange={(e) => { setQueueId(e.target.value); setPage(0); }}
          className="rounded border border-line bg-panel-2 px-2 py-1.5 text-sm"
        >
          {queues.map((q) => (
            <option key={q.id} value={q.id}>{q.name}</option>
          ))}
        </select>
      </header>

      <nav aria-label="Status filter" className="flex flex-wrap gap-1 border-b border-line px-4 py-2">
        {FILTERS.map((f) => (
          <button
            key={f.label}
            aria-pressed={filter === f.value}
            onClick={() => { setFilter(f.value); setPage(0); }}
            className={`rounded px-2.5 py-1 text-xs font-semibold uppercase tracking-wide2 transition-colors ${
              filter === f.value
                ? "bg-pulse/15 text-pulse"
                : "text-muted hover:text-fg"
            }`}
          >
            {f.label}
          </button>
        ))}
      </nav>

      {error && (
        <p role="alert" className="border-b border-err/30 bg-err/10 px-4 py-2 text-xs text-err">
          {error}
        </p>
      )}

      <div className="overflow-x-auto scroll-thin">
        <table className="w-full text-left text-sm">
          <thead>
            <tr className="border-b border-line text-[10px] uppercase tracking-grand text-muted">
              <th className="px-4 py-2 font-semibold">ID</th>
              <th className="px-4 py-2 font-semibold">Type</th>
              <th className="px-4 py-2 font-semibold">Status</th>
              <th className="px-4 py-2 font-semibold">Attempts</th>
              <th className="px-4 py-2 font-semibold">Created</th>
              <th className="px-4 py-2 font-semibold sr-only">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {data?.items.map((j) => (
              <tr key={j.id} className="hover:bg-panel-2">
                <td className="px-4 py-2 font-mono text-xs text-muted">#{j.id}</td>
                <td className="px-4 py-2">
                  <button
                    onClick={() => setSelected(j)}
                    className="font-medium text-fg underline-offset-2 hover:text-pulse hover:underline"
                  >
                    {j.jobType}
                  </button>
                </td>
                <td className="px-4 py-2"><StatusBadge status={j.status} /></td>
                <td className="px-4 py-2 text-xs text-muted">{j.attempts}/{j.maxAttempts}</td>
                <td className="px-4 py-2 text-xs text-muted">
                  {new Date(j.createdAt).toLocaleString()}
                </td>
                <td className="px-4 py-2 text-right">
                  {(j.status === "queued" || j.status === "scheduled") && (
                    <button
                      onClick={() => cancel(j.id)}
                      className="rounded border border-line px-2 py-0.5 text-[11px] uppercase tracking-wide2 text-muted hover:border-err/40 hover:text-err"
                    >
                      Cancel
                    </button>
                  )}
                </td>
              </tr>
            ))}
            {data && data.items.length === 0 && (
              <tr>
                <td colSpan={6} className="px-4 py-8 text-center text-sm text-muted">
                  No jobs match this filter. Submit one with the curl in the backend README.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>

      <footer className="flex items-center justify-between border-t border-line px-4 py-2 text-xs text-muted">
        <span>{data ? `${data.total} total` : "…"}</span>
        <div className="flex items-center gap-2">
          <button
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="rounded border border-line px-2 py-1 uppercase tracking-wide2 hover:text-fg disabled:opacity-40"
          >
            Prev
          </button>
          <span>page {page + 1} / {totalPages}</span>
          <button
            disabled={page + 1 >= totalPages}
            onClick={() => setPage((p) => p + 1)}
            className="rounded border border-line px-2 py-1 uppercase tracking-wide2 hover:text-fg disabled:opacity-40"
          >
            Next
          </button>
        </div>
      </footer>

      {selected && <ExecutionDrawer job={selected} onClose={() => setSelected(null)} />}
    </section>
  );
}
