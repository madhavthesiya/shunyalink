"use client";

import { useState } from "react";
import { ClickChart, TopList } from "@/components/links/click-chart";
import { StateBanner } from "@/components/links/link-state";
import { linkState, type LinkData } from "@/lib/links";
import { cn } from "@/lib/utils";

const withoutScheme = (url = "") => url.replace(/^https?:\/\//, "").replace(/\/$/, "");

/** One link, opened: its safety, its clicks, its details. The dashboard and the home page both use it. */
export function LinkPanel({ link, className }: { link: LinkData; className?: string }) {
  const [tab, setTab] = useState<"Clicks" | "Details">("Clicks");
  const state = linkState(link);
  const details = [
    ["Goes to", withoutScheme(link.longUrl)],
    ["Tags", link.tags?.join(", ") || "None"],
    ["Password", link.passwordProtected ? "Needed to open it" : "None"],
    ["On your bio page", link.showOnBio ? "Yes" : "No"],
  ];

  return (
    <section aria-label={link.title || link.shortId} className={cn("flex min-w-0 flex-col gap-4 p-5 text-left", className)}>
      <div>
        <h3 className="text-2xl leading-tight font-semibold">{link.title || link.shortId}</h3>
        <p className="text-[0.95rem] wrap-anywhere text-muted-foreground">/{link.shortId} goes to {withoutScheme(link.longUrl)}</p>
      </div>
      {state && <StateBanner state={state} />}
      <div className="-mx-1 flex border-b">
        {(["Clicks", "Details"] as const).map((name) => (
          <button key={name} type="button" aria-pressed={tab === name} onClick={() => setTab(name)}
            className="-mb-px border-b-3 border-transparent px-2.5 py-2 text-muted-foreground aria-pressed:border-foreground aria-pressed:font-semibold aria-pressed:text-foreground">
            {name}
          </button>
        ))}
      </div>
      {tab === "Clicks" ? (
        <>
          <ClickChart key={link.shortId} series={link.timeSeries ?? {}} />
          <TopList counts={link.countries ?? {}} />
        </>
      ) : (
        <dl>
          {details.map(([name, value]) => (
            <div key={name} className="flex justify-between gap-6 border-b py-3 last:border-0">
              <dt className="text-muted-foreground">{name}</dt>
              <dd className="text-right font-semibold wrap-anywhere">{value}</dd>
            </div>
          ))}
        </dl>
      )}
    </section>
  );
}
