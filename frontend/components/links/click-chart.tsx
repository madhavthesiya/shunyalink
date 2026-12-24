"use client";

import { useState } from "react";
import { everyDay, shortDay } from "@/lib/links";
import { cn } from "@/lib/utils";

const clicks = (n: number) => `${n.toLocaleString("en-IN")} ${n === 1 ? "click" : "clicks"}`;

/** Up to this many bars with clicks, each shows its number: most links get clicks on only a few days, and more numbers would crowd the chart. */
const FEW = 5;

/**
 * Clicks per day, or per week over a long time. Pointing at a bar, or tabbing to it, shows its number. A day without
 * clicks draws nothing: the axis is the zero, and a row of stubs would read as a broken line (ADR 0063).
 */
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
  const busy = bars.filter(({ n }) => n > 0);
  const few = busy.length <= FEW;
  // Busy days side by side: only the tallest of them gets a number (the first, if tied), as two wouldn't fit in a narrow chart
  const numbered = new Set<number>();
  let top = -1; // the tallest of the run so far
  if (few) bars.forEach(({ n }, i) => {
    if (!n) return;
    if (!bars[i - 1]?.n) top = i; // a run starts here
    else if (n > bars[top].n) {
      numbered.delete(top);
      top = i;
    }
    numbered.add(top);
  });
  // Clicks on only a few of the days: how few is the news. On one day, that day is all there is to say.
  const when = step === 1 && few && busy.length < bars.length ? (busy.length === 1 ? `, all on ${busy[0].name}` : `, all on ${busy.length} of them`) : "";
  // The busiest day (or week), said only if it stands alone, and not again when it's the one day already named
  const peaks = bars.filter(({ n }) => n === max);
  const busiest = peaks.length === 1 && !(when && busy.length === 1) ? `, most ${step === 1 ? "on" : "in the"} ${peaks[0].name.replace(/^W/, "w")}` : "";

  return (
    <div>
      <p className="mb-2 text-lg font-semibold">{bar ? `${bar.name}: ${clicks(bar.n)}` : `${clicks(total)} in ${days.length} days${when}${busiest}`}</p>
      <div className={cn("flex items-end border-b border-muted-foreground", tall ? "h-64" : "h-36", bars.length > 40 ? "gap-px" : "gap-1")} onMouseLeave={() => setAt(undefined)}>
        {bars.map(({ name, n }, i) => (
          <button key={i} type="button" aria-label={`${name}: ${clicks(n)}`}
            className="group flex h-full min-w-0 flex-1 flex-col items-center justify-end rounded-t-xs hover:bg-muted focus-visible:bg-muted"
            onMouseEnter={() => setAt(i)} onFocus={() => setAt(i)} onBlur={() => setAt(undefined)}>
            {numbered.has(i) && <span aria-hidden className="mb-1 text-sm leading-5 font-semibold whitespace-nowrap tabular-nums">{n.toLocaleString("en-IN")}</span>}
            {/* A number on top takes its line out of the height, so the tallest bar still fits */}
            {n > 0 && <span className="w-full max-w-6 rounded-t-sm bg-safe group-hover:bg-foreground group-focus-visible:bg-foreground"
              style={{ height: `max(2px, calc((100% - ${few ? "1.5rem" : "0px"}) * ${n / max}))` }} />}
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
