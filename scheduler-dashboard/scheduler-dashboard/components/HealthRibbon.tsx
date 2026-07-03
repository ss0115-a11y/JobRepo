"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import type { MetricsOverview } from "@/lib/types";
import type { SocketStatus } from "@/lib/useMetricsSocket";

interface Props {
  live: MetricsOverview | null;
  socket: SocketStatus;
}

/**
 * The switchboard strip. Numbers arrive over the socket; a slow REST poll
 * covers the gap only while the socket is down.
 */
export function HealthRibbon({ live, socket }: Props) {
  const [fallback, setFallback] = useState<MetricsOverview | null>(null);

  useEffect(() => {
    if (socket === "live") return;
    let alive = true;
    const load = () => api.overview().then((m) => alive && setFallback(m)).catch(() => {});
    load();
    const t = setInterval(load, 5000);
    return () => { alive = false; clearInterval(t); };
  }, [socket]);

  const m = live ?? fallback;
  const util = m && m.capacity > 0 ? Math.min(100, Math.round((m.inFlight / m.capacity) * 100)) : 0;

  const cells: { label: string; value: string; tone?: string }[] = [
    { label: "Throughput", value: m ? `${m.jobsPerSec.toFixed(2)}/s` : "—" },
    { label: "Queue depth", value: m ? String(m.queued) : "—" },
    { label: "Scheduled", value: m ? String(m.scheduled) : "—" },
    {
      label: "In flight",
      value: m ? `${m.inFlight} / ${m.capacity}` : "—",
      tone: util > 85 ? "text-warn" : undefined,
    },
    { label: "Workers", value: m ? `${m.workersActive} up · ${m.workersDraining} draining` : "—" },
    { label: "Dead letter", value: m ? String(m.dlq) : "—", tone: m && m.dlq > 0 ? "text-err" : undefined },
  ];

  return (
    <section aria-label="System health" className="border-y border-line bg-panel">
      <div className="mx-auto grid max-w-7xl grid-cols-2 divide-line sm:grid-cols-3 lg:grid-cols-6 lg:divide-x">
        {cells.map((c) => (
          <div key={c.label} className="px-5 py-4">
            <div className="text-[10px] font-semibold uppercase tracking-grand text-muted">
              {c.label}
            </div>
            <div className={`mt-1 font-display text-2xl uppercase tracking-wide2 ${c.tone ?? "text-fg"}`}>
              {c.value}
            </div>
          </div>
        ))}
      </div>
      {m && m.capacity > 0 && (
        <div className="h-0.5 w-full bg-panel-2" aria-hidden>
          <div
            className="h-full bg-pulse transition-[width] duration-500"
            style={{ width: `${util}%` }}
          />
        </div>
      )}
    </section>
  );
}
