"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import type { ExecutionRow, JobSummary, LogRow } from "@/lib/types";
import { StatusBadge } from "./StatusBadge";

interface Props {
  job: JobSummary;
  onClose: () => void;
}

/** Slide-over showing every attempt of a job with its persisted logs. */
export function ExecutionDrawer({ job, onClose }: Props) {
  const [executions, setExecutions] = useState<ExecutionRow[] | null>(null);
  const [logs, setLogs] = useState<Record<number, LogRow[]>>({});
  const [open, setOpen] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api.executions(job.id).then(setExecutions).catch((e) => setError(e.message));
  }, [job.id]);

  const toggle = async (execId: number) => {
    if (open === execId) return setOpen(null);
    setOpen(execId);
    if (!logs[execId]) {
      try {
        const rows = await api.logs(execId);
        setLogs((l) => ({ ...l, [execId]: rows }));
      } catch (e) {
        setError(e instanceof Error ? e.message : "Failed to load logs");
      }
    }
  };

  return (
    <div className="fixed inset-0 z-40" role="dialog" aria-modal="true" aria-label={`Job ${job.id} executions`}>
      <button aria-label="Close" onClick={onClose} className="absolute inset-0 bg-ink/70" />
      <aside className="absolute right-0 top-0 h-full w-full max-w-lg animate-rise overflow-y-auto border-l border-line bg-panel p-5 scroll-thin">
        <header className="flex items-start justify-between gap-4">
          <div>
            <div className="text-[10px] font-semibold uppercase tracking-grand text-muted">
              Job #{job.id}
            </div>
            <h3 className="font-display text-xl uppercase tracking-wide2">{job.jobType}</h3>
            <div className="mt-2 flex items-center gap-2 text-xs text-muted">
              <StatusBadge status={job.status} />
              <span>attempt {job.attempts}/{job.maxAttempts}</span>
            </div>
          </div>
          <button
            onClick={onClose}
            className="rounded border border-line px-2.5 py-1 text-xs uppercase tracking-wide2 text-muted hover:text-fg"
          >
            Close
          </button>
        </header>

        {job.lastError && (
          <p className="mt-4 rounded border border-err/30 bg-err/10 p-3 font-mono text-xs text-err">
            {job.lastError}
          </p>
        )}

        <h4 className="mt-6 text-[10px] font-semibold uppercase tracking-grand text-muted">
          Executions
        </h4>

        {error && <p role="alert" className="mt-2 text-xs text-err">{error}</p>}
        {executions === null && !error && <p className="mt-2 text-sm text-muted">Loading…</p>}
        {executions?.length === 0 && (
          <p className="mt-2 text-sm text-muted">No attempts yet — the job hasn't been claimed.</p>
        )}

        <ul className="mt-2 space-y-2">
          {executions?.map((ex) => (
            <li key={ex.id} className="rounded border border-line bg-panel-2">
              <button
                onClick={() => toggle(ex.id)}
                aria-expanded={open === ex.id}
                className="flex w-full items-center justify-between px-3 py-2 text-left text-sm"
              >
                <span>
                  Attempt {ex.attemptNumber}
                  <span className={`ml-2 text-xs ${ex.status === "succeeded" ? "text-ok" : ex.status === "running" ? "text-warn" : "text-err"}`}>
                    {ex.status}
                  </span>
                </span>
                <span className="text-xs text-muted">
                  {ex.durationMs != null ? `${ex.durationMs} ms` : "—"}
                </span>
              </button>
              {open === ex.id && (
                <div className="border-t border-line px-3 py-2">
                  {ex.errorMessage && (
                    <p className="mb-2 font-mono text-xs text-err">
                      {ex.errorType}: {ex.errorMessage}
                    </p>
                  )}
                  {!logs[ex.id] && <p className="text-xs text-muted">Loading logs…</p>}
                  {logs[ex.id]?.length === 0 && (
                    <p className="text-xs text-muted">No log lines for this attempt.</p>
                  )}
                  <ol className="space-y-1 font-mono text-xs">
                    {logs[ex.id]?.map((l) => (
                      <li key={l.id} className="flex gap-2">
                        <span className="shrink-0 text-muted">
                          {new Date(l.ts).toLocaleTimeString()}
                        </span>
                        <span
                          className={
                            l.level === "error" ? "text-err"
                            : l.level === "warn" ? "text-warn"
                            : "text-fg"
                          }
                        >
                          {l.message}
                        </span>
                      </li>
                    ))}
                  </ol>
                </div>
              )}
            </li>
          ))}
        </ul>
      </aside>
    </div>
  );
}
