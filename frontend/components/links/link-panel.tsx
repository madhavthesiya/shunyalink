"use client";

import { useState } from "react";
import { CopyButton } from "@/components/copy-button";
import { DownloadQrButton, OpenButton, ShareButton } from "@/components/link-actions";
import { CheckList } from "@/components/links/check-list";
import { ClickChart, TopList } from "@/components/links/click-chart";
import { StateBanner } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import type { Schema } from "@/lib/api";
import { linkState, readableCounts, type LinkData } from "@/lib/links";
import { inWords } from "@/lib/reasons";
import { API_URL } from "@/lib/site";

const withoutScheme = (url = "") => url.replace(/^https?:\/\//, "").replace(/\/$/, "");
const action = "h-10 px-3.5";

export type LinkAction = "edit" | "bio" | "delete" | "stats" | "check";
const TABS = ["Clicks", "Checks", "Details"] as const;

/** One link, opened: its safety, its clicks, its details. The dashboard and the home page both use it. */
export function LinkPanel({ link, security, loading, onCopy, onAction }: {
  link: LinkData;
  /** Undefined while it loads, null if it can't be had. */
  security?: Schema<"LinkSecurity"> | null;
  loading?: boolean;
  onCopy: (link: LinkData) => Promise<boolean> | void;
  onAction: (action: LinkAction) => void;
}) {
  const [tab, setTab] = useState<(typeof TABS)[number]>("Clicks");
  const state = linkState(link);
  const why = state === "blocked" || state === "review" ? security?.checks?.find(({ result }) => linkState({ securityState: result }) === state) : undefined;
  const name = link.title || link.shortId;
  const address = `${API_URL}/${link.shortId}`;
  const details = [
    ["Goes to", withoutScheme(link.longUrl)],
    ["Tags", link.tags?.join(", ") || "None"],
    ["Password", link.passwordProtected ? "Needed to open it" : "None"],
  ];

  return (
    <section aria-label={name} className="flex min-w-0 flex-col gap-4 p-5 text-left">
      <div>
        <h3 className="text-2xl leading-tight font-semibold wrap-anywhere">{name}</h3>
        <p className="line-clamp-2 text-[0.95rem] wrap-anywhere text-muted-foreground">Goes to {withoutScheme(link.longUrl)}</p>
      </div>
      <div className="flex items-center gap-3 rounded-md bg-muted py-1.5 pr-1.5 pl-3.5">
        <span className="min-w-0 flex-1 truncate font-semibold">{withoutScheme(API_URL)}/{link.shortId}</span>
        <CopyButton key={link.shortId} className="h-10 px-4" onCopy={() => onCopy(link)} />
      </div>
      {state && <StateBanner state={state} reason={inWords(why?.reasons)[0]} checkedAt={link.lastCheckedAt} />}
      {/* Sharing first, then changing it: two rows, so the one that deletes is never next to the ones that share */}
      <div className="flex flex-wrap gap-2">
        <DownloadQrButton shortId={link.shortId ?? ""} className={action} />
        <ShareButton url={address} title={name} className={action} />
        <OpenButton url={address} className={action} />
      </div>
      <div className="flex gap-2">
        <Button variant="outline" className={action} onClick={() => onAction("edit")}>Edit</Button>
        <Button variant="outline" className={`${action} text-blocked-ink`} onClick={() => onAction("delete")}>Delete</Button>
      </div>
      <div className="-mx-1 flex border-b">
        {TABS.map((name) => (
          <button key={name} type="button" aria-pressed={tab === name} onClick={() => setTab(name)}
            className="-mb-px border-b-3 border-transparent px-2.5 py-2 text-muted-foreground aria-pressed:border-foreground aria-pressed:font-semibold aria-pressed:text-foreground">
            {name}
          </button>
        ))}
      </div>
      {tab === "Checks" ? (
        security ? <CheckList security={security} onCheck={() => onAction("check")} />
          : security === null ? <p>{"The checks can't be shown right now."}</p>
          : <div role="status" aria-label="Loading checks" className="h-44 animate-pulse rounded-md bg-muted" />
      ) : tab === "Details" ? (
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
          <TopList counts={readableCounts("countries", link.countries)} />
        </>
      )}
      {tab === "Clicks" && <button type="button" className="self-start underline underline-offset-4" onClick={() => onAction("stats")}>See devices and sources too</button>}
    </section>
  );
}
