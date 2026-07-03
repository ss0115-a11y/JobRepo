"use client";

import { useEffect, useRef, useState } from "react";
import type { MetricsOverview, StreamEvent } from "./types";

const WS_URL = process.env.NEXT_PUBLIC_WS_URL ?? "ws://localhost:8080/ws/metrics";
const MAX_EVENTS = 200;

export type SocketStatus = "connecting" | "live" | "down";

/**
 * Single socket for the whole dashboard. Reconnects with capped exponential
 * backoff. Exposes the latest metrics snapshot and a ring buffer of raw events
 * for the stream terminal. No polling anywhere while the socket is live.
 */
export function useMetricsSocket() {
  const [status, setStatus] = useState<SocketStatus>("connecting");
  const [metrics, setMetrics] = useState<MetricsOverview | null>(null);
  const [events, setEvents] = useState<StreamEvent[]>([]);
  const [jobEventTick, setJobEventTick] = useState(0); // bump -> explorer refetch
  const retryRef = useRef(0);

  useEffect(() => {
    let ws: WebSocket | null = null;
    let closedByUs = false;
    let timer: ReturnType<typeof setTimeout>;

    const connect = () => {
      setStatus("connecting");
      ws = new WebSocket(WS_URL);

      ws.onopen = () => {
        retryRef.current = 0;
        setStatus("live");
      };

      ws.onmessage = (raw) => {
        let evt: StreamEvent;
        try { evt = JSON.parse(raw.data); } catch { return; }
        if (evt.type === "metrics") setMetrics(evt.data);
        if (evt.type === "job_event") setJobEventTick((t) => t + 1);
        setEvents((prev) => {
          const next = [...prev, evt];
          return next.length > MAX_EVENTS ? next.slice(next.length - MAX_EVENTS) : next;
        });
      };

      ws.onclose = () => {
        if (closedByUs) return;
        setStatus("down");
        const delay = Math.min(15000, 500 * 2 ** retryRef.current++);
        timer = setTimeout(connect, delay);
      };

      ws.onerror = () => ws?.close();
    };

    connect();
    return () => {
      closedByUs = true;
      clearTimeout(timer);
      ws?.close();
    };
  }, []);

  return { status, metrics, events, jobEventTick };
}
