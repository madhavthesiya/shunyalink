"use client";

import { useEffect, useRef, useState } from "react";
import { level, type Day, type Practice } from "@/lib/cp";

const SHADES = ["var(--heat-0)", "var(--heat-1)", "var(--heat-2)", "var(--heat-3)", "var(--heat-4)"];
const MONTH = new Intl.DateTimeFormat("en-IN", { month: "short", timeZone: "UTC" });
const LONG = new Intl.DateTimeFormat("en-IN", { weekday: "short", day: "numeric", month: "short", year: "numeric", timeZone: "UTC" });
const date = (day: Day) => new Date(`${day.date}T00:00:00Z`);
const counted = (n: number, unit: string) => `${n.toLocaleString("en-IN")} ${n === 1 ? unit : `${unit}s`}`;

/**
 * A square per day for the past year, a column per week, darker for busier days. On a phone the year doesn't fit, so
 * it scrolls, and starts scrolled to today. Pointing at a day says what it holds, in words under the squares.
 * Framed, it's a card of its own; unframed, it sits inside another card (GitHub's) under a smaller heading.
 */
export function Heatmap({ year, sources, unit = "submission", id = "practice-title", framed = true }: {
  year: Practice; sources: string; unit?: "submission" | "contribution"; id?: string; framed?: boolean;
}) {
  const amount = (n: number) => counted(n, unit);
  const Heading = framed ? "h2" : "h3";
  const [picked, setPicked] = useState<Day | null>(null);
  const scroller = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = scroller.current;
    if (el) el.scrollLeft = el.scrollWidth;
  }, []);

  // A month's name over the first week that starts in it, when there's room since the last name
  const months: (string | null)[] = [];
  let lastLabel = -3;
  for (const [i, week] of year.weeks.entries()) {
    const starts = i > 0 && date(week[0]).getUTCMonth() !== date(year.weeks[i - 1][0]).getUTCMonth();
    months.push(starts && i - lastLabel >= 3 ? MONTH.format(date(week[0])) : null);
    if (months[i]) lastLabel = i;
  }

  return (
    <section aria-labelledby={id} className={framed ? "rounded-2xl border border-(--line) bg-(--card) p-5" : "mt-5"}>
      <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
        <Heading id={id} className={framed ? "text-lg font-bold" : "font-bold"}>{amount(year.total)} in the past year</Heading>
        <p className="text-(--ink-soft)">{sources}</p>
      </div>
      <div ref={scroller} className="mt-4 overflow-x-auto pb-1">
        <div className="w-max" role="img" aria-label={`${amount(year.total)} on ${year.activeDays} days in the past year. Longest streak ${year.longest} days.`}>
          <div className="grid auto-cols-[12px] grid-flow-col gap-[3px] pb-1 text-xs text-(--ink-soft)" aria-hidden>
            {months.map((name, i) => <span key={i} className="h-4 overflow-visible whitespace-nowrap">{name}</span>)}
          </div>
          <div className="grid grid-flow-col grid-rows-7 gap-[3px]" onPointerLeave={() => setPicked(null)}>
            {year.weeks.flat().map((day) => (
              <span
                key={day.date}
                className="size-[12px] rounded-[2px]"
                style={day.count === null ? undefined : { background: SHADES[level(day.count, year.most)] }}
                onPointerEnter={() => setPicked(day.count === null ? null : day)}
              />
            ))}
          </div>
        </div>
      </div>
      <div className="mt-2 flex flex-wrap items-center justify-between gap-x-4 gap-y-2 text-sm text-(--ink-soft)">
        <p className="min-h-5" aria-hidden>
          {picked ? `${picked.count ? amount(picked.count) : `No ${unit}s`} on ${LONG.format(date(picked))}` : "Point at a day to see it"}
        </p>
        <p className="flex items-center gap-1" aria-hidden>
          Less
          {SHADES.map((shade) => <span key={shade} className="size-[11px] rounded-[2px]" style={{ background: shade }} />)}
          More
        </p>
      </div>
    </section>
  );
}
