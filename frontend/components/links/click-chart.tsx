"use client";

import { useState } from "react";
import { everyDay, shortDay } from "@/lib/links";
import { cn } from "@/lib/utils";

const clicks = (n: number) => `${n.toLocaleString("en-IN")} ${n === 1 ? "click" : "clicks"}`;

/** Clicks per day, or per week over a long time. Pointing at a bar, or tabbing to it, shows its number. */
export function ClickChart({ series, tall }: { series: Record<string, number>; tall?: boolean }) {
  const [at, setAt] = useState<number>();
  const days = everyDay(series);
  if (!days.length) return <p className="text-muted-foreground">No clicks yet.</p>;

  const step = days.length > 92 ? 7 : 1;
  const bars = days.flatMap(([iso], i) => (i % step ? [] : [{ name: step === 1 ? shortDay(iso) : `Week from ${shortDay(iso)}`, n: days.slice(i, i + step).reduce((sum, [, n]) => sum + n, 0) }]));
  const max = Math.max(...bars.map(({ n }) => n), 1);
  const total = days.reduce((sum, [, n]) => sum + n, 0);
  const bar = at === undefined ? undefined : bars[at];
  if (!total) return <p className="text-muted-foreground">No clicks in these {days.length} days. Share the link, and each click shows up here.</p>;
  // The busiest day (or week), said only if it stands alone
  const peaks = bars.filter(({ n }) => n === max);
  const busiest = peaks.length === 1 ? `, most ${step === 1 ? "on" : "in the"} ${peaks[0].name.replace(/^W/, "w")}` : "";

  return (
    <div>
      <p className="mb-2 text-lg font-semibold">{bar ? `${bar.name}: ${clicks(bar.n)}` : `${clicks(total)} in ${days.length} days${busiest}`}</p>
      <div className={cn("flex items-end border-b border-muted-foreground", tall ? "h-64" : "h-36", bars.length > 40 ? "gap-px" : "gap-1")} onMouseLeave={() => setAt(undefined)}>
        {bars.map(({ name, n }, i) => (
          <button key={i} type="button" aria-label={`${name}: ${clicks(n)}`} className="group flex h-full min-w-0 flex-1 items-end"
            onMouseEnter={() => setAt(i)} onFocus={() => setAt(i)} onBlur={() => setAt(undefined)}>
            <span className="w-full rounded-t-xs bg-safe group-hover:bg-foreground group-focus-visible:bg-foreground" style={{ height: `max(2px, ${(n / max) * 100}%)` }} />
          </button>
        ))}
      </div>
      <div className="mt-1 flex justify-between text-[0.95rem] text-muted-foreground"><span>{shortDay(days[0][0])}</span><span>{shortDay(days[days.length - 1][0])}</span></div>
    </div>
  );
}

/** The biggest few of something, such as countries. One measure, so one colour. The name never gets cut: the bar goes under it. */
export function TopList({ counts, limit = 3 }: { counts: Record<string, number>; limit?: number }) {
  const top = Object.entries(counts).sort(([, a], [, b]) => b - a).slice(0, limit);
  return (
    <ul className="flex flex-col gap-3">
      {top.map(([name, n]) => (
        <li key={name}>
          <span className="flex items-baseline justify-between gap-3">
            <span className="min-w-0 wrap-anywhere">{name}</span>
            <span className="tabular-nums">{n.toLocaleString("en-IN")}</span>
          </span>
          <span aria-hidden className="mt-1 block h-2 rounded-r-xs bg-safe" style={{ width: `${Math.max((n / top[0][1]) * 100, 1)}%` }} />
        </li>
      ))}
    </ul>
  );
}
