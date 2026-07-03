import type { JobStatus } from "@/lib/types";

const STYLES: Record<JobStatus, string> = {
  queued: "text-pulse border-pulse/40 bg-pulse/10",
  scheduled: "text-muted border-line bg-panel-2",
  claimed: "text-warn border-warn/40 bg-warn/10",
  running: "text-warn border-warn/40 bg-warn/10",
  completed: "text-ok border-ok/40 bg-ok/10",
  failed: "text-err border-err/40 bg-err/10",
  dead_letter: "text-err border-err/60 bg-err/20",
  cancelled: "text-muted border-line bg-panel-2",
};

const LABELS: Record<JobStatus, string> = {
  queued: "Queued",
  scheduled: "Scheduled",
  claimed: "Claimed",
  running: "Running",
  completed: "Completed",
  failed: "Failed",
  dead_letter: "DLQ",
  cancelled: "Cancelled",
};

export function StatusBadge({ status }: { status: JobStatus }) {
  return (
    <span
      className={`inline-block rounded border px-2 py-0.5 text-[11px] font-semibold uppercase tracking-wide2 ${STYLES[status]}`}
    >
      {LABELS[status]}
    </span>
  );
}
