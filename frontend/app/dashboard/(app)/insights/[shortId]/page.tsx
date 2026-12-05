"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useState } from "react";
import { ClickChart, TopList } from "@/components/links/click-chart";
import { Button } from "@/components/ui/button";
import { useLink } from "@/hooks/use-links";
import { lastDays, shortDay } from "@/lib/links";

const RANGES = [["7d", "7 days"], ["30d", "30 days"], ["all", "All time"]] as const;

export default function InsightsPage() {
  const { shortId } = useParams<{ shortId: string }>();
  const [range, setRange] = useState<(typeof RANGES)[number][0]>("30d");
  const { data: link, isPending, error, refetch } = useLink(shortId, range);

  const back = <Link href={`/dashboard?link=${shortId}`} className="inline-flex items-center underline underline-offset-4">Back to the link</Link>;
  if (error) return <div role="alert" className="flex flex-col items-start gap-4 p-8"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button>{back}</div>;

  const series = link?.timeSeries ?? {};
  const lists = [["Countries", link?.countries], ["Devices", link?.devices], ["Came from", link?.referrers]] as const;

  return (
    <div className="w-full max-w-6xl px-4 py-8 sm:px-8">
      {back}
      <div className="mt-4 mb-8 flex flex-wrap items-end justify-between gap-5">
        <div className="min-w-0">
          <h1 className="display text-4xl wrap-anywhere">{link ? link.title || link.shortId : "…"}</h1>
          <p className="mt-2 text-muted-foreground">
            {link && <>{(link.clickCount ?? 0).toLocaleString("en-IN")} clicks since it was made{link.lastAccessedTime && <>, the last on {shortDay(link.lastAccessedTime.slice(0, 10))}</>}</>}
          </p>
        </div>
        <div className="flex rounded-md bg-muted p-1">
          {RANGES.map(([value, name]) => (
            <button key={value} type="button" aria-pressed={range === value} onClick={() => setRange(value)} className="h-10 rounded-sm px-3.5 aria-pressed:bg-foreground aria-pressed:font-semibold aria-pressed:text-background">{name}</button>
          ))}
        </div>
      </div>
      {isPending ? (
        <div role="status" aria-label="Loading clicks" className="h-72 animate-pulse rounded-md bg-muted" />
      ) : (
        <>
          <ClickChart key={range} tall series={range === "all" ? series : lastDays(range === "7d" ? 7 : 30, series)} />
          <div className="mt-10 grid gap-x-12 gap-y-10 md:grid-cols-3">
            {lists.map(([name, counts = {}]) => (
              <section key={name}>
                <h2 className="mb-3 text-xl font-semibold">{name}</h2>
                {Object.keys(counts).length ? <TopList counts={counts} limit={8} /> : <p className="text-muted-foreground">Nothing yet.</p>}
              </section>
            ))}
          </div>
          <p className="mt-12 text-[0.95rem] text-muted-foreground">
            {link?.analyticsCollectionStartedAt && <>These details were first collected on {shortDay(link.analyticsCollectionStartedAt.slice(0, 10))}. </>}
            <a href="https://db-ip.com" className="underline underline-offset-4">IP Geolocation by DB-IP</a>
          </p>
        </>
      )}
    </div>
  );
}
