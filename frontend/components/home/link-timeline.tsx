"use client";

import { useState } from "react";
import { StateBanner } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import { shortDay } from "@/lib/links";
import { cn } from "@/lib/utils";

const LAST = 180, BAD = 131;
const date = (n: number) => shortDay(new Date(Date.UTC(2026, 5, 6 + n)).toISOString().slice(0, 10));

// Clicks between a few known days. Whole-number arithmetic, so the server and every browser draw the same path.
const KNOWN = [[0, 12], [18, 42], [34, 20], [66, 96], [92, 30], [112, 70], [BAD, 24]];
const CLICKS = Array.from({ length: BAD }, (_, n) => {
  const next = KNOWN.findIndex(([day]) => day > n);
  const [[fromDay, from], [toDay, to]] = [KNOWN[next - 1], KNOWN[next]];
  return Math.floor(from + ((to - from) * (n - fromDay)) / (toDay - fromDay)) + ((n * 37) % 11) - (n % 7 > 4 ? 6 : 0);
});
const AREA = `M0 110${CLICKS.map((n, day) => `L${day} ${110 - n}`).join("")}L${BAD - 1} 110Z`;
const MONTHS = [[25, "Jul"], [56, "Aug"], [87, "Sep"], [117, "Oct"], [148, "Nov"]] as const;

function story(day: number) {
  if (day === 0) return "You make the link. Its page is checked first, and nothing is found.";
  if (day < BAD) return `${CLICKS[day]} people open it. Its page was checked again this morning, and it's still fine.`;
  if (day === BAD) return "The site has changed hands. Google now lists it as phishing, and the link stops.";
  return "The link stays stopped. Anyone who opens an old message sees a warning.";
}

/** One example link, from the day it's made to the day it's stopped. Why one check isn't enough. */
export function LinkTimeline() {
  const [day, setDay] = useState(BAD);
  const bad = day >= BAD;
  const at = `${(day / LAST) * 100}%`;

  return (
    <div>
      <div className="relative h-64 rounded-md has-focus-visible:outline-3 has-focus-visible:outline-offset-4 sm:h-72">
        <div className="absolute inset-x-0 top-0 bottom-8 border-b-2 border-deep-line">
          {[false, true].map((past) => (
            <svg key={String(past)} viewBox={`0 0 ${LAST} 110`} preserveAspectRatio="none" aria-hidden className={cn("absolute inset-x-0 bottom-0 h-[85%] w-full", !past && "opacity-35")}
              style={past ? { clipPath: `inset(0 calc(100% - ${at}) 0 0)` } : undefined}>
              <path d={AREA} fill="#4cbd86" />
            </svg>
          ))}
          <span aria-hidden className="absolute -bottom-0.5 h-1.5 bg-signal" style={{ left: `${(BAD / LAST) * 100}%`, right: 0 }} />
          <span aria-hidden className={cn("absolute top-0 bottom-0 w-0.75 -translate-x-1/2", bad ? "bg-signal" : "bg-white")} style={{ left: at }}>
            <span className={cn("absolute top-0 left-1/2 h-9 w-6.5 -translate-x-1/2 rounded-[50%] border-6", bad ? "border-signal bg-signal" : "border-white bg-deep")} />
          </span>
        </div>
        {MONTHS.map(([start, name]) => (
          <span key={name} aria-hidden className="absolute bottom-0 -translate-x-1/2 text-[0.95rem] text-deep-soft" style={{ left: `${(start / LAST) * 100}%` }}>{name}</span>
        ))}
        <input type="range" min={0} max={LAST} value={day} onChange={(e) => setDay(Number(e.target.value))}
          aria-label="Day in the example link's life" aria-valuetext={date(day)} className="absolute inset-0 m-0 size-full cursor-ew-resize opacity-0" />
      </div>
      <div className="mt-8 grid gap-x-12 gap-y-5 md:grid-cols-[14rem_minmax(0,1fr)_21rem]">
        <p className="display text-5xl sm:text-6xl">{date(day)}</p>
        <div aria-live="polite" className="text-xl md:min-h-[5.5rem]">{story(day)}</div>
        <div className="surface self-start overflow-hidden rounded-md"><StateBanner state={bad ? "blocked" : "safe"} /></div>
      </div>
      <div className="mt-5 flex flex-wrap items-center gap-2.5">
        {([["The day it's made", 0], ["A normal day", 90], ["The day it turns bad", BAD]] as const).map(([name, to]) => (
          <Button key={name} variant="outline" aria-pressed={day === to} onClick={() => setDay(to)}>{name}</Button>
        ))}
        <p className="text-deep-soft">An example link. Drag across the chart.</p>
      </div>
    </div>
  );
}
