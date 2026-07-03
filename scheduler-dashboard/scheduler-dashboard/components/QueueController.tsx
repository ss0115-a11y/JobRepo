"use client";

import { useState } from "react";
import { api } from "@/lib/api";
import type { QueueStats } from "@/lib/types";

interface Props {
  queues: QueueStats[];
  onChanged: () => void; // parent refetches queue list
}

/**
 * Pause stops NEW claims on the workers' next poll tick; in-flight jobs finish.
 * Concurrency is the cluster-wide cap enforced at claim time.
 */
export function QueueController({ queues, onChanged }: Props) {
  const [busy, setBusy] = useState<string | null>(null);
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);

  const run = async (id: string, fn: () => Promise<void>) => {
    setBusy(id);
    setError(null);
    try {
      await fn();
      onChanged();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Request failed");
    } finally {
      setBusy(null);
    }
  };

  return (
    <section aria-label="Queue controller" className="rounded-lg border border-line bg-panel">
      <header className="border-b border-line px-4 py-3">
        <h2 className="font-display text-sm uppercase tracking-grand text-pulse">Queues</h2>
      </header>

      {error && (
        <p role="alert" className="border-b border-err/30 bg-err/10 px-4 py-2 text-xs text-err">
          {error}
        </p>
      )}

      {queues.length === 0 && (
        <p className="px-4 py-6 text-sm text-muted">
          No queues yet. Seed one with the SQL in the backend README, then refresh.
        </p>
      )}

      <ul className="divide-y divide-line">
        {queues.map((q) => {
          const draft = drafts[q.id] ?? String(q.concurrencyLimit);
          const dirty = Number(draft) !== q.concurrencyLimit;
          return (
            <li key={q.id} className="px-4 py-3">
              <div className="flex items-center justify-between gap-2">
                <div className="min-w-0">
                  <div className="flex items-center gap-2">
                    <span className="truncate font-semibold">{q.name}</span>
                    {q.isPaused && (
                      <span className="rounded border border-warn/40 bg-warn/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide2 text-warn">
                        Paused
                      </span>
                    )}
                  </div>
                  <div className="mt-1 text-xs text-muted">
                    {q.queued} queued · {q.inFlight} in flight · {q.completed} done
                    {q.dlq > 0 && <span className="text-err"> · {q.dlq} DLQ</span>}
                  </div>
                </div>

                <button
                  disabled={busy === q.id}
                  onClick={() =>
                    run(q.id, () => (q.isPaused ? api.resumeQueue(q.id) : api.pauseQueue(q.id)))
                  }
                  className={`shrink-0 rounded border px-3 py-1.5 text-xs font-semibold uppercase tracking-wide2 transition-colors disabled:opacity-50 ${
                    q.isPaused
                      ? "border-ok/40 text-ok hover:bg-ok/10"
                      : "border-warn/40 text-warn hover:bg-warn/10"
                  }`}
                >
                  {q.isPaused ? "Resume" : "Pause"}
                </button>
              </div>

              <div className="mt-3 flex items-center gap-2">
                <label
                  htmlFor={`conc-${q.id}`}
                  className="text-[10px] font-semibold uppercase tracking-grand text-muted"
                >
                  Concurrency cap
                </label>
                <input
                  id={`conc-${q.id}`}
                  type="number"
                  min={0}
                  value={draft}
                  onChange={(e) => setDrafts((d) => ({ ...d, [q.id]: e.target.value }))}
                  className="w-20 rounded border border-line bg-panel-2 px-2 py-1 text-sm text-fg"
                />
                {dirty && (
                  <button
                    disabled={busy === q.id || Number.isNaN(Number(draft))}
                    onClick={() => run(q.id, () => api.setConcurrency(q.id, Number(draft)))}
                    className="rounded border border-pulse/50 px-2.5 py-1 text-xs font-semibold uppercase tracking-wide2 text-pulse hover:bg-pulse/10 disabled:opacity-50"
                  >
                    Apply
                  </button>
                )}
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
