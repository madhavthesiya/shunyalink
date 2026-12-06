"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useId, useRef, useState } from "react";
import { toast } from "sonner";
import { FormError } from "@/components/form";
import { StateChip } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import { ApiError, api, type Schema } from "@/lib/api";
import { checkedAgo } from "@/lib/links";
import { reportsInWords, reviewState, type ReviewItem } from "@/lib/review";

/**
 * The operator's queue (ADR 0050). Not in the menu: an operator bookmarks it, and to anyone else it doesn't exist, the same
 * answer the server gives.
 */
export default function ReviewPage() {
  const { data, error, refetch } = useQuery({
    queryKey: ["review"],
    queryFn: () => api<ReviewItem[]>("/api/v1/admin/review", { auth: true }),
    retry: (count, failure) => !(failure instanceof ApiError && failure.status === 404) && count < 1,
  });

  if (error instanceof ApiError && error.status === 404) {
    return (
      <div className="w-full max-w-3xl px-4 py-8 sm:px-8">
        <h1 className="display mb-4 text-4xl">Nothing here</h1>
        <p>This page isn&apos;t part of your account.</p>
      </div>
    );
  }

  return (
    <div className="w-full max-w-3xl px-4 py-8 sm:px-8">
      <h1 className="display text-4xl">Review</h1>
      <p className="mt-2 mb-8 max-w-prose text-muted-foreground">
        Links the checks couldn&apos;t settle, and links visitors reported. Held links come first: their owners are waiting.
      </p>
      {data ? (
        data.length === 0 ? (
          <p className="border-t py-7 text-lg">Nothing needs a decision. New reports and held links will show up here.</p>
        ) : (
          <ul className="flex flex-col">{data.map((item) => <Item key={`${item.shortId}-${item.securityVersion}`} item={item} />)}</ul>
        )
      ) : error ? (
        <div role="alert" className="flex flex-col items-start gap-4 border-t py-7"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button></div>
      ) : <div role="status" aria-label="Loading the queue" className="h-48 animate-pulse rounded-md bg-muted" />}
    </div>
  );
}

function Item({ item }: { item: ReviewItem }) {
  const client = useQueryClient();
  const decision = useRef<"ALLOW" | "BLOCK">("ALLOW");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const reasonId = useId();
  const state = item.state && reviewState(item.state);
  const reports = reportsInWords(item.reports ?? 0, item.reasons ?? []);
  const name = item.title || `/${item.shortId}`;

  async function decide(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const reason = String(new FormData(event.currentTarget).get("reason") ?? "");
    setBusy(true);
    setError("");
    try {
      const outcome = await api<Schema<"ReviewOutcome">>(`/api/v1/admin/review/${encodeURIComponent(item.shortId ?? "")}`, {
        method: "POST", auth: true, json: { decision: decision.current, reason, securityVersion: item.securityVersion },
      });
      toast(outcome.state === "BLOCKED" ? `Blocked ${name}. Its owner gets an email.` : `Allowed ${name}. It works again.`);
      await client.invalidateQueries({ queryKey: ["review"] });
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "That didn't work. Try again.");
      if (failure instanceof ApiError && failure.status === 409) await client.invalidateQueries({ queryKey: ["review"] });
    } finally {
      setBusy(false);
    }
  }

  return (
    <li className="grid gap-5 border-t py-7">
      <div className="flex flex-wrap items-start justify-between gap-x-6 gap-y-2">
        <h2 className="min-w-0 text-xl font-semibold wrap-anywhere">{name}</h2>
        {state && <StateChip state={state} />}
      </div>
      <dl className="grid gap-x-6 gap-y-1 text-[0.95rem] @lg:grid-cols-[8rem_minmax(0,1fr)]">
        <dt className="text-muted-foreground">Goes to</dt>
        <dd className="font-semibold break-all">{item.longUrl}</dd>
        <dt className="text-muted-foreground">Short link</dt>
        <dd>/{item.shortId}</dd>
        <dt className="text-muted-foreground">Last check</dt>
        <dd>{item.lastCheckedAt ? checkedAgo(item.lastCheckedAt) : "Never finished"}</dd>
      </dl>
      {reports && (
        <div className="rounded-md bg-blocked-wash px-4 py-3 text-blocked-ink">
          <p className="font-semibold">{reports}</p>
          {(item.notes ?? []).map((note) => <blockquote key={note} className="mt-1 wrap-anywhere">&ldquo;{note}&rdquo;</blockquote>)}
        </div>
      )}
      <form onSubmit={decide} className="flex flex-col gap-3">
        <label htmlFor={reasonId} className="font-semibold">Why</label>
        <textarea id={reasonId} name="reason" required maxLength={500} rows={2} placeholder="What you found, for whoever reads this next"
          className="rounded-md border-[1.5px] border-input bg-card px-3 py-2.5 text-base" />
        <FormError>{error}</FormError>
        <div className="flex flex-wrap gap-3">
          <Button type="submit" variant="outline" disabled={busy} onClick={() => { decision.current = "ALLOW"; }}>Allow</Button>
          <Button type="submit" variant="signal" disabled={busy} onClick={() => { decision.current = "BLOCK"; }}>Block</Button>
        </div>
      </form>
    </li>
  );
}
