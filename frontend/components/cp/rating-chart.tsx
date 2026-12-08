"use client";

import { useState } from "react";
import { CF_RANKS, scale, type Series } from "@/lib/cp";

const when = (seconds: number) => new Date(seconds * 1000).toLocaleDateString("en-IN", { month: "short", year: "numeric", timeZone: "UTC" });
const signed = (n: number) => `${n >= 0 ? "+" : "−"}${Math.abs(n)}`;
/** Points sit a little in from the edges, so the first and last dots aren't cut in half */
const x = (i: number, n: number) => 2 + (n === 1 ? 48 : (i * 96) / (n - 1));

/**
 * The rating after every contest, one platform at a time. Codeforces gets its rank bands behind the line, so a
 * visitor sees what each rating means. The drawing is stretched to the box; dots and text are HTML on top, so they
 * keep their shape and size at any width.
 */
export function RatingChart({ series }: { series: Series[] }) {
  const [tab, setTab] = useState(0);
  const [picked, setPicked] = useState<number | null>(null);
  const { platform, points } = series[tab];
  const n = points.length;
  const ratings = points.map((p) => p.rating);
  const { lo, hi, ticks } = scale(ratings);
  const y = (rating: number) => ((hi - rating) / (hi - lo)) * 100;
  const best = Math.max(...ratings);
  const bestAt = ratings.lastIndexOf(best);
  const last = points[n - 1];
  const change = last.rating - points[n - 2].rating;

  const bands = platform === "Codeforces"
    ? CF_RANKS.map((rank, i) => {
      const top = y(Math.min(CF_RANKS[i + 1]?.from ?? Infinity, hi));
      const bottom = y(Math.max(rank.from, lo));
      return { ...rank, top, height: bottom - top };
    }).filter((band) => band.height > 0)
    : [];

  const point = picked === null ? null : points[picked];

  return (
    <section aria-labelledby="rating-title" className="min-w-0 flex-[2_1_28rem] rounded-2xl border border-(--line) bg-(--card) p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="rating-title" className="text-lg font-bold">{platform} rating</h2>
        {series.length > 1 && (
          <div className="flex gap-1 rounded-lg bg-(--wash) p-1">
            {series.map((s, i) => (
              <button
                key={s.platform}
                type="button"
                aria-pressed={i === tab}
                onClick={() => { setTab(i); setPicked(null); }}
                className="h-9 rounded-md px-3 font-semibold text-(--ink-soft) aria-pressed:bg-(--card) aria-pressed:text-(--ink) aria-pressed:shadow-sm"
              >
                {s.platform}
              </button>
            ))}
          </div>
        )}
      </div>
      <p className="mt-1 text-(--ink-soft)">
        {last.rating} now, {best} at best, after {n} contests. Last: {last.name ? `${last.name}, ` : ""}{signed(change)}.
      </p>

      <div className="mt-4 flex gap-2">
        {/* The rating scale, as HTML so it stays readable when the drawing stretches */}
        <div className="relative w-10 shrink-0 text-right text-xs text-(--ink-soft) tabular-nums" aria-hidden>
          {ticks.map((t) => <span key={t} className="absolute right-0 -translate-y-1/2" style={{ top: `${y(t)}%` }}>{t}</span>)}
        </div>
        <div
          className="relative h-56 min-w-0 flex-1 outline-offset-4 sm:h-64"
          tabIndex={0}
          role="group"
          aria-label={`${platform} rating, ${n} contests from ${when(points[0].time)} to ${when(last.time)}: from ${points[0].rating} to ${last.rating}, best ${best}. Use the arrow keys to go through the contests.`}
          onKeyDown={(e) => {
            if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
            e.preventDefault();
            const from = picked ?? (e.key === "ArrowLeft" ? n : -1);
            setPicked(Math.min(Math.max(from + (e.key === "ArrowRight" ? 1 : -1), 0), n - 1));
          }}
          onBlur={() => setPicked(null)}
        >
          {bands.map((band) => (
            <div key={band.name} aria-hidden className="absolute inset-x-0" style={{ top: `${band.top}%`, height: `${band.height}%` }}>
              <div className="absolute inset-0 opacity-15 dark:opacity-25" style={{ background: band.colour }} />
              {band.height >= 12 && <span className="absolute top-1 right-2 text-xs font-semibold text-(--ink-soft)">{band.name}</span>}
            </div>
          ))}
          {ticks.map((t) => <div key={t} aria-hidden className="absolute inset-x-0 border-t border-(--line)" style={{ top: `${y(t)}%` }} />)}

          <svg viewBox="0 0 100 100" preserveAspectRatio="none" className="absolute inset-0 size-full overflow-visible" aria-hidden onPointerLeave={() => setPicked(null)}>
            <polyline
              points={points.map((p, i) => `${x(i, n)},${y(p.rating)}`).join(" ")}
              fill="none" stroke="currentColor" strokeWidth={2} strokeLinejoin="round" vectorEffect="non-scaling-stroke"
              className="text-(--deep) dark:text-(--safe-ink)"
            />
            {point && picked !== null && (
              <line x1={x(picked, n)} x2={x(picked, n)} y1={0} y2={100} stroke="currentColor" strokeOpacity={0.45} strokeDasharray="4 4" vectorEffect="non-scaling-stroke" />
            )}
            {points.map((_, i) => (
              <rect key={i} x={x(i, n) - 48 / Math.max(n - 1, 1)} y={0} width={96 / Math.max(n - 1, 1)} height={100} fill="transparent" onPointerEnter={() => setPicked(i)} />
            ))}
          </svg>

          {points.map((p, i) => {
            const end = i === n - 1;
            const peak = i === bestAt;
            return (
              <span
                key={i}
                aria-hidden
                className={`pointer-events-none absolute -translate-1/2 rounded-full border-2 border-(--card) ${end ? "size-3.5 bg-(--signal)" : peak ? "size-3.5 bg-(--deep) dark:bg-(--safe-ink)" : "size-2.5 bg-(--deep) dark:bg-(--safe-ink)"} ${picked === i ? "ring-2 ring-(--ink)" : ""}`}
                style={{ left: `${x(i, n)}%`, top: `${y(p.rating)}%` }}
              />
            );
          })}

          {point && picked !== null && (
            <span
              role="status"
              className="pointer-events-none absolute top-1 z-10 w-60 rounded-lg bg-(--ink) px-3 py-2 text-sm leading-snug text-(--paper) shadow-lg"
              style={{ left: `clamp(0px, calc(${x(picked, n)}% - 120px), calc(100% - 240px))` }}
            >
              <b className="text-base">{point.rating}</b>{" "}
              {picked > 0 ? signed(point.rating - points[picked - 1].rating) : "first contest"}
              <br />
              <span className="opacity-80">{point.name ? `${point.name}, ` : ""}{when(point.time)}</span>
            </span>
          )}
        </div>
      </div>
      <div className="mt-2 ml-12 flex justify-between text-xs text-(--ink-soft)" aria-hidden>
        <span>{when(points[0].time)}</span>
        <span>{when(last.time)}</span>
      </div>
    </section>
  );
}
