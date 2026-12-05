"use client";

import { useState } from "react";
import { climb, type Rated } from "@/lib/cp";

const W = 1280;
const H = 420;
const when = (seconds: number) => new Date(seconds * 1000).toLocaleDateString("en-IN", { day: "numeric", month: "short", year: "numeric" });
const pct = (value: number, of: number) => `${(value / of) * 100}%`;
/** Where the page's text column starts (max-w-6xl with px-5, sm:px-8), so labels line up with the headline */
const TEXT_EDGE = "max(var(--pad), calc((100% - 72rem) / 2 + var(--pad)))";

/**
 * Someone's Codeforces rating, drawn as a mountain: each layer of rock is a rank, a flag marks the best rating.
 * Pointing at it (or moving along it with the arrow keys) shows each contest; the table under it lists them all.
 */
export function Climb({ history }: { history: Rated[] }) {
  const shape = climb(history, W, H);
  const [picked, setPicked] = useState<number | null>(null);
  const contest = picked === null ? null : history[picked];
  const point = picked === null ? null : shape.points[picked];
  const step = W / Math.max(history.length - 1, 1);
  const first = history[0];
  const latest = history[history.length - 1];
  const flagTop = Math.max(shape.peak.y - 64, 2);
  const flagOnRight = shape.peak.x > W * 0.7;
  // Rank names sit near the right edge, in the part of each layer that is below the line there
  const labels = shape.layers.flatMap((layer) => {
    const top = Math.max(layer.top, shape.last.y + 10);
    const bottom = layer.top + layer.height;
    return bottom - top >= 40 ? [{ name: layer.name, middle: (top + bottom) / 2 }] : [];
  });

  return (
    <figure className="relative m-0 overflow-x-clip [--pad:1.25rem] sm:[--pad:2rem]">
      <div
        className="relative outline-offset-4"
        tabIndex={0}
        role="group"
        aria-label={`Codeforces rating, ${history.length} contests from ${when(first.ratingUpdateTimeSeconds)} to ${when(latest.ratingUpdateTimeSeconds)}: from ${first.newRating} to ${latest.newRating}, best ${shape.peak.rating}. Use the arrow keys to go through the contests.`}
        onKeyDown={(e) => {
          if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
          e.preventDefault();
          const from = picked ?? (e.key === "ArrowLeft" ? history.length : -1);
          setPicked(Math.min(Math.max(from + (e.key === "ArrowRight" ? 1 : -1), 0), history.length - 1));
        }}
        onBlur={() => setPicked(null)}
      >
        {/* Stretched to a taller shape on phones; lines keep their width, and all text and marks are HTML */}
        <svg viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" className="block h-60 w-full sm:h-auto" aria-hidden onPointerLeave={() => setPicked(null)}>
          <clipPath id="climb-hill"><polygon points={shape.area} /></clipPath>
          <g clipPath="url(#climb-hill)">
            {shape.layers.map((layer) => <rect key={layer.name} x={0} y={layer.top} width={W} height={layer.height} fill={layer.colour} />)}
          </g>
          <polyline points={shape.line} fill="none" stroke="currentColor" strokeWidth={3} strokeLinejoin="round" vectorEffect="non-scaling-stroke" />
          <line x1={shape.peak.x} x2={shape.peak.x} y1={flagTop} y2={shape.peak.y} stroke="currentColor" strokeWidth={3} vectorEffect="non-scaling-stroke" />
          {shape.goal && <line x1={0} x2={W} y1={shape.goal.y} y2={shape.goal.y} stroke="currentColor" strokeOpacity={0.6} strokeWidth={2} strokeDasharray="6 8" vectorEffect="non-scaling-stroke" />}
          {point && <line x1={point.x} x2={point.x} y1={0} y2={H} stroke="currentColor" strokeOpacity={0.5} strokeDasharray="4 5" vectorEffect="non-scaling-stroke" />}
          {history.map((_, i) => (
            <rect key={i} x={i * step - step / 2} y={0} width={step} height={H} fill="transparent" onPointerEnter={() => setPicked(i)} />
          ))}
        </svg>

        {/* Text is HTML over the drawing, so it stays readable at any width */}
        <span className={`pointer-events-none absolute -mt-0.5 text-sm font-bold whitespace-nowrap sm:text-base ${flagOnRight ? "-translate-x-full pr-9" : "pl-9"}`} style={{ left: pct(shape.peak.x, W), top: pct(flagTop, H) }}>
          Best, {shape.peak.rating}
        </span>
        <span
          className="pointer-events-none absolute h-4 w-7 bg-(--peach)"
          style={{ left: pct(shape.peak.x, W), top: pct(flagTop, H), translate: flagOnRight ? "-100% 0" : "0 0", clipPath: flagOnRight ? "polygon(100% 0, 0 50%, 100% 100%)" : "polygon(0 0, 100% 50%, 0 100%)" }}
        />
        {shape.goal && (
          <span className="pointer-events-none absolute -translate-y-full pb-1 text-sm font-semibold opacity-90 sm:text-base" style={{ top: pct(shape.goal.y, H), left: TEXT_EDGE }}>
            {shape.goal.name}, {shape.goal.rating}
          </span>
        )}
        <span className="pointer-events-none absolute size-4 -translate-1/2 rounded-full border-[3px] border-current bg-(--peach)" style={{ left: pct(shape.last.x, W), top: pct(shape.last.y, H) }} />
        {labels.map((label) => (
          <span key={label.name} className="pointer-events-none absolute right-6 hidden -translate-y-1/2 text-sm font-bold text-white sm:block" style={{ top: pct(label.middle, H) }}>
            {label.name}
          </span>
        ))}
        {contest && point && (
          <span
            role="status"
            className="pointer-events-none absolute top-2 z-10 rounded-lg bg-(--ink) px-3 py-2 text-sm leading-snug w-60 text-(--paper) shadow-lg"
            style={{ left: `clamp(0px, calc(${pct(point.x, W)} - 120px), calc(100% - 240px))` }}
          >
            <b className="text-base">{contest.newRating}</b>{" "}
            {contest.oldRating ? `${contest.newRating >= contest.oldRating ? "+" : "−"}${Math.abs(contest.newRating - contest.oldRating)}` : "first contest"}
            <br />
            <span className="opacity-80">{contest.contestName ? `${contest.contestName}, ` : ""}{when(contest.ratingUpdateTimeSeconds)}</span>
          </span>
        )}
      </div>
    </figure>
  );
}
