"use client";

import { useCallback, useEffect, useState } from "react";
import { api } from "@/lib/api";
import type { QueueStats } from "@/lib/types";
import { useMetricsSocket } from "@/lib/useMetricsSocket";
import { HealthRibbon } from "@/components/HealthRibbon";
import { QueueController } from "@/components/QueueController";
import { JobExplorer } from "@/components/JobExplorer";
import { StreamTerminal } from "@/components/StreamTerminal";

export default function DashboardPage() {
  const { status, metrics, events, jobEventTick } = useMetricsSocket();
  const [queues, setQueues] = useState<QueueStats[]>([]);
  const [apiDown, setApiDown] = useState(false);

  const loadQueues = useCallback(() => {
    api.queues()
      .then((q) => { setQueues(q); setApiDown(false); })
      .catch(() => setApiDown(true));
  }, []);

  useEffect(() => {
    loadQueues();
    const t = setInterval(loadQueues, 5000); // queue stats are cheap; WS covers the rest
    return () => clearInterval(t);
  }, [loadQueues]);

  return (
    <main className="min-h-screen pb-12">
      <header className="mx-auto flex max-w-7xl items-baseline justify-between px-5 py-6">
        <h1 className="font-display text-3xl uppercase tracking-grand text-fg">
          Dispatch<span className="text-pulse">/</span>Control
        </h1>
        <p className="hidden text-xs uppercase tracking-wide2 text-muted sm:block">
          Distributed job scheduler
        </p>
      </header>

      <HealthRibbon live={metrics} socket={status} />

      {apiDown && (
        <p role="alert" className="mx-auto mt-4 max-w-7xl px-5 text-sm text-err">
          Can&apos;t reach the API at {process.env.NEXT_PUBLIC_API_BASE ?? "http://localhost:8080/api/v1"}.
          Start the backend (`mvn spring-boot:run`) and this page will recover on its own.
        </p>
      )}

      <div className="mx-auto mt-6 grid max-w-7xl gap-6 px-5 lg:grid-cols-3">
        <div className="lg:col-span-1">
          <QueueController queues={queues} onChanged={loadQueues} />
        </div>
        <div className="lg:col-span-2">
          <JobExplorer queues={queues} jobEventTick={jobEventTick} />
        </div>
      </div>

      <div className="mx-auto mt-6 max-w-7xl px-5">
        <StreamTerminal events={events} status={status} />
      </div>
    </main>
  );
}
