"use client";

import { useId, useState } from "react";
import { Field, FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useSubmit } from "@/hooks/use-submit";
import { REASONS, reportFailure, sendReport, shortIdFrom, type ReportReason } from "@/lib/report";
import { API_URL } from "@/lib/site";

/**
 * Report a link (ADR 0049). With `shortId` the link is known (a warning or password page); without it the visitor pastes it.
 * A report asks for a check now. It never blocks a link by itself, and the page doesn't claim it does.
 */
export function ReportForm({ shortId }: { shortId?: string }) {
  const [sent, setSent] = useState(false);
  const noteId = useId();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    const code = shortId ?? shortIdFrom(String(form.get("link") ?? ""));
    if (!code) throw new Error(`That isn't a ShunyaLink. Paste the whole link, like ${example()}.`);
    try {
      await sendReport(code, form.get("reason") as ReportReason, String(form.get("note") ?? ""));
    } catch (failure) {
      throw new Error(reportFailure(failure));
    }
    setSent(true);
  });

  return (
    <div className="flex flex-col gap-5">
      <div role="status" className="empty:absolute">
        {sent && (
          <p className="rounded-md bg-safe-wash px-4 py-3 text-safe-ink">
            <strong>Thank you.</strong> We&apos;re checking the link again now. A report alone never blocks a link: the check decides.
          </p>
        )}
      </div>
      {!sent && (
        <form onSubmit={onSubmit} className="flex flex-col gap-6">
          {!shortId && <Field label="The link" name="link" placeholder={example()} autoComplete="off" spellCheck={false} required />}
          <fieldset className="flex flex-col gap-1">
            <legend className="mb-2 font-semibold">What&apos;s wrong with it?</legend>
            {REASONS.map(([value, words]) => (
              <label key={value} className="flex min-h-11 cursor-pointer items-center gap-3">
                <input type="radio" name="reason" value={value} required className="size-5 shrink-0 accent-current" />
                {words}
              </label>
            ))}
          </fieldset>
          <div className="flex flex-col gap-1.5">
            <label htmlFor={noteId} className="font-semibold">Anything we should know? <span className="font-normal text-muted-foreground">(optional)</span></label>
            <textarea id={noteId} name="note" maxLength={500} rows={3} aria-describedby={`${noteId}-hint`}
              className="rounded-md border-[1.5px] border-input bg-card px-3 py-2.5 text-base" />
            <p id={`${noteId}-hint`} className="text-sm text-muted-foreground">Don&apos;t include your passwords or other personal details.</p>
          </div>
          <FormError>{error}</FormError>
          <Button type="submit" variant={shortId ? "outline" : "signal"} size="lg" disabled={busy} className="self-start">
            {busy ? "Sending…" : "Send the report"}
          </Button>
        </form>
      )}
    </div>
  );
}

/** A made-up link on our own short-link address, so the example matches whatever domain the site runs on. */
function example() {
  return `${new URL(API_URL).host}/abc123`;
}
