"use client";

import { useState } from "react";
import { everyDay, shortDay } from "@/lib/links";

const clicks = (n: number) => `${n.toLocaleString("en-IN")} ${n === 1 ? "click" : "clicks"}`;

/** Clicks per day. Pointing at a day, or tabbing to it, shows that day's number. */
export function ClickChart({ series }: { series: Record<string, number> }) {
  const [at, setAt] = useState<number>();
  const days = everyDay(series);
  if (!days.length) return <p className="text-muted-foreground">No clicks in the last 30 days.</p>;

  const max = Math.max(...days.map(([, n]) => n), 1);
  const total = days.reduce((sum, [, n]) => sum + n, 0);
  const day = at === undefined ? undefined : days[at];

  return (
    <div>
      <p className="mb-2 text-lg font-semibold">{day ? `${shortDay(day[0])}: ${clicks(day[1])}` : `${clicks(total)} in ${days.length} days`}</p>
      <div className="flex h-36 items-end gap-1 border-b border-muted-foreground" onMouseLeave={() => setAt(undefined)}>
        {days.map(([iso, n], i) => (
          <button key={iso} type="button" aria-label={`${shortDay(iso)}: ${clicks(n)}`} className="group flex h-full min-w-0 flex-1 items-end"
            onMouseEnter={() => setAt(i)} onFocus={() => setAt(i)} onBlur={() => setAt(undefined)}>
            <span className="w-full rounded-t-xs bg-safe group-hover:bg-foreground group-focus-visible:bg-foreground" style={{ height: `max(2px, ${(n / max) * 100}%)` }} />
          </button>
        ))}
      </div>
      <div className="mt-1 flex justify-between text-[0.95rem] text-muted-foreground"><span>{shortDay(days[0][0])}</span><span>{shortDay(days[days.length - 1][0])}</span></div>
    </div>
  );
}

/** The biggest few of something, such as countries. One measure, so one colour. */
export function TopList({ counts, limit = 3 }: { counts: Record<string, number>; limit?: number }) {
  const top = Object.entries(counts).sort(([, a], [, b]) => b - a).slice(0, limit);
  return (
    <ul className="flex flex-col gap-2">
      {top.map(([name, n]) => (
        <li key={name} className="grid grid-cols-[5.5rem_1fr_auto] items-center gap-3">
          <span className="truncate">{name}</span>
          <span className="h-3 rounded-r-xs bg-safe" style={{ width: `${Math.max((n / top[0][1]) * 100, 1)}%` }} />
          <span className="min-w-9 text-right tabular-nums">{n.toLocaleString("en-IN")}</span>
        </li>
      ))}
    </ul>
  );
}
