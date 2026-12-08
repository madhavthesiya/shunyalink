"use client";

import { useQuery } from "@tanstack/react-query";
import { copy, CopyButton } from "@/components/copy-button";
import { Button } from "@/components/ui/button";
import { ApiError, api } from "@/lib/api";
import { usageGroups, usageText, type Usage } from "@/lib/usage";

/** An id for a heading: aria-labelledby reads a space as the start of another id. */
const slug = (title: string) => `usage-${title.toLowerCase().replace(/[^a-z0-9]+/g, "-")}`;

/**
 * The operator's usage numbers: totals and the last 7 days, never a person or a link. The owner's own account and links are
 * left out, so the numbers are other people's. Like Review, it doesn't exist for anyone else.
 */
export default function UsagePage() {
  const { data, error, refetch, isFetching } = useQuery({
    queryKey: ["usage"],
    queryFn: () => api<Usage>("/api/v1/admin/usage", { auth: true }),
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

  const readAt = data?.readAt && new Date(data.readAt).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" });

  return (
    <div className="w-full max-w-3xl px-4 py-8 sm:px-8">
      <h1 className="display text-4xl">Usage</h1>
      <p className="mt-2 mb-6 max-w-prose text-muted-foreground">
        How many people use ShunyaLink and what they do with it. Your own account and links are left out. To see a week&apos;s
        visits, copy these now and compare with next week&apos;s.
      </p>
      {data ? (
        <>
          <div className="mb-8 flex flex-wrap items-center gap-3">
            <CopyButton variant="outline" onCopy={() => copy(usageText(data))}>Copy as text</CopyButton>
            <Button variant="ghost" disabled={isFetching} onClick={() => refetch()}>{isFetching ? "Reading…" : "Read again"}</Button>
            {readAt && <p className="text-sm text-muted-foreground">Read {readAt}</p>}
          </div>
          <div className="grid gap-10">
            {usageGroups(data).map((group) => (
              <section key={group.title} aria-labelledby={slug(group.title)}>
                <h2 id={slug(group.title)} className="mb-2 text-lg font-semibold">{group.title}</h2>
                {group.rows.length === 0 ? (
                  <p className="border-t py-3 text-muted-foreground">No links yet.</p>
                ) : (
                  <dl>
                    {group.rows.map((row) => (
                      <div key={row.label} className="flex items-baseline justify-between gap-6 border-t py-2.5">
                        <dt>{row.label}</dt>
                        <dd className="text-xl font-semibold tabular-nums">{row.value.toLocaleString("en-IN")}</dd>
                      </div>
                    ))}
                  </dl>
                )}
              </section>
            ))}
          </div>
        </>
      ) : error ? (
        <div role="alert" className="flex flex-col items-start gap-4 border-t py-7"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button></div>
      ) : <div role="status" aria-label="Loading the numbers" className="h-96 animate-pulse rounded-md bg-muted" />}
    </div>
  );
}
