"use client";

import { useEffect, useRef } from "react";
import type { StreamEvent } from "@/lib/types";
import type { SocketStatus } from "@/lib/useMetricsSocket";

interface Props {
  events: StreamEvent[];
  status: SocketStatus;
}

const GLYPH: Record<string, { mark: string; tone: string }> = {
  completed: { mark: "✓", tone: "text-ok" },
  retry_scheduled: { mark: "↻", tone: "text-warn" },
  dead_letter: { mark: "✕", tone: "text-err" },
  heartbeat: { mark: "♥", tone: "text-pulse" },
  metrics: { mark: "·", tone: "text-muted" },
};

function line(e: StreamEvent): { key: string; ts: string; mark: string; tone: string; text: string } | null {
  if (e.type === "job_event") {
    const g = GLYPH[e.data.event];
    const err = e.data.error ? ` — ${e.data.error}` : "";
    return {
      key: `j${e.data.jobId}-${e.data.attempt}-${e.data.ts}`,
      ts: e.data.ts,
      ...g,
      text: `job #${e.data.jobId} ${e.data.jobType} ${e.data.event.replace("_", " ")} (attempt ${e.data.attempt}, ${e.data.durationMs}ms)${err}`,
    };
  }
  if (e.type === "heartbeat") {
    return {
      key: `h${e.data.workerId}-${e.data.ts}`,
      ts: e.data.ts,
      ...GLYPH.heartbeat,
      text: `worker ${e.data.workerId.slice(0, 8)} ${e.data.status} · ${e.data.activeJobs} active`,
    };
  }
  return null; // metrics snapshots feed the ribbon, not the tape
}

/** The live tape: every engine event, the moment it happens. No polling. */
export function StreamTerminal({ events, status }: Props) {
  const endRef = useRef<HTMLDivElement>(null);
  const boxRef = useRef<HTMLDivElement>(null);

  // stick to bottom only if the user is already there
  useEffect(() => {
    const box = boxRef.current;
    if (!box) return;
    const nearBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 60;
    if (nearBottom) endRef.current?.scrollIntoView({ block: "end" });
  }, [events]);

  const rows = events.map(line).filter((r): r is NonNullable<ReturnType<typeof line>> => r !== null);

  return (
    <section aria-label="Live event stream" className="rounded-lg border border-line bg-panel">
      <header className="flex items-center justify-between border-b border-line px-4 py-3">
        <h2 className="font-display text-sm uppercase tracking-grand text-pulse">Stream</h2>
        <span className="flex items-center gap-2 text-[11px] uppercase tracking-wide2 text-muted">
          <span
            aria-hidden
            className={`h-2 w-2 rounded-full ${
              status === "live" ? "bg-ok animate-blink" : status === "connecting" ? "bg-warn" : "bg-err"
            }`}
          />
          {status === "live" ? "ws connected" : status === "connecting" ? "connecting…" : "socket down — retrying"}
        </span>
      </header>
      <div ref={boxRef} className="h-56 overflow-y-auto px-4 py-3 font-mono text-xs scroll-thin">
        {rows.length === 0 && (
          <p className="text-muted">
            Waiting for events — submit a job (try jobType &quot;flaky&quot;) and watch it land here.
          </p>
        )}
        <ol>
          {rows.map((r) => (
            <li key={r.key} className="flex gap-2 py-0.5">
              <span className="shrink-0 text-muted">{new Date(r.ts).toLocaleTimeString()}</span>
              <span className={`shrink-0 ${r.tone}`}>{r.mark}</span>
              <span className="text-fg/90">{r.text}</span>
            </li>
          ))}
        </ol>
        <div ref={endRef} />
      </div>
    </section>
  );
}
