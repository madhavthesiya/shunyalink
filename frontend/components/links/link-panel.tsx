"use client";

import { useState } from "react";
import { ClickChart, TopList } from "@/components/links/click-chart";
import { StateBanner } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { linkState, type LinkData } from "@/lib/links";

const withoutScheme = (url = "") => url.replace(/^https?:\/\//, "").replace(/\/$/, "");

export type LinkAction = "copy" | "qr" | "edit" | "bio" | "delete" | "stats";

/** One link, opened: its safety, its clicks, its details. The dashboard and the home page both use it. */
export function LinkPanel({ link, loading, onAction }: { link: LinkData; loading?: boolean; onAction: (action: LinkAction) => void }) {
  const [tab, setTab] = useState<"Clicks" | "Details">("Clicks");
  const state = linkState(link);
  const name = link.title || link.shortId;
  const details = [
    ["Goes to", withoutScheme(link.longUrl)],
    ["Tags", link.tags?.join(", ") || "None"],
    ["Password", link.passwordProtected ? "Needed to open it" : "None"],
  ];

  return (
    <section aria-label={name} className="flex min-w-0 flex-col gap-4 p-5 text-left">
      <div>
        <h3 className="text-2xl leading-tight font-semibold wrap-anywhere">{name}</h3>
        <p className="line-clamp-2 text-[0.95rem] wrap-anywhere text-muted-foreground">/{link.shortId} goes to {withoutScheme(link.longUrl)}</p>
      </div>
      {state && <StateBanner state={state} />}
      <div className="flex gap-2">
        <Button className="h-10 px-3.5" onClick={() => onAction("copy")}>Copy link</Button>
        <Button variant="outline" className="h-10 px-3.5" onClick={() => onAction("qr")}>QR code</Button>
        <Button variant="outline" className="h-10 px-3.5" onClick={() => onAction("edit")}>Edit</Button>
      </div>
      <div className="-mx-1 flex border-b">
        {(["Clicks", "Details"] as const).map((name) => (
          <button key={name} type="button" aria-pressed={tab === name} onClick={() => setTab(name)}
            className="-mb-px border-b-3 border-transparent px-2.5 py-2 text-muted-foreground aria-pressed:border-foreground aria-pressed:font-semibold aria-pressed:text-foreground">
            {name}
          </button>
        ))}
      </div>
      {tab === "Details" ? (
        <dl>
          {details.map(([name, value]) => (
            <div key={name} className="flex justify-between gap-6 border-b py-3">
              <dt className="text-muted-foreground">{name}</dt>
              <dd className="text-right font-semibold wrap-anywhere">{value}</dd>
            </div>
          ))}
          <div className="flex items-center justify-between gap-6 py-3">
            <dt className="text-muted-foreground">On your bio page</dt>
            <dd><Switch checked={link.showOnBio ?? false} onCheckedChange={() => onAction("bio")} aria-label={`Show ${name} on your bio page`} className="align-middle" /></dd>
          </div>
        </dl>
      ) : loading ? (
        <div role="status" aria-label="Loading clicks" className="h-44 animate-pulse rounded-md bg-muted" />
      ) : (
        <>
          <ClickChart key={link.shortId} series={link.timeSeries ?? {}} />
          <TopList counts={link.countries ?? {}} />
        </>
      )}
      {tab === "Details"
        ? <button type="button" className="self-start font-semibold text-blocked-ink underline underline-offset-4" onClick={() => onAction("delete")}>Delete this link</button>
        : <button type="button" className="self-start underline underline-offset-4" onClick={() => onAction("stats")}>See all numbers</button>}
    </section>
  );
}
