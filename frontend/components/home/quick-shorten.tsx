"use client";

import { useState } from "react";
import { Field, FormError, PasswordField } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useSubmit } from "@/hooks/use-submit";
import { api, type Schema } from "@/lib/api";
import { API_URL } from "@/lib/site";

export function QuickShorten() {
  const [link, setLink] = useState<Schema<"ShortenResponse">>();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    const value = (name: string) => form.get(name)?.toString().trim() || undefined;
    const url = value("longUrl") ?? "";
    setLink(await api<Schema<"ShortenResponse">>("/api/v1/url/shorten", {
      method: "POST",
      auth: true, // a logged-in person's link goes to their dashboard
      json: {
        longUrl: /^https?:\/\//i.test(url) ? url : `https://${url}`,
        customAlias: value("customAlias")?.toLowerCase(),
        expiryDays: value("expiryDays"),
        password: value("password"),
      },
    }));
  });

  if (link?.shortUrl) return <Result shortUrl={link.shortUrl} shortId={link.shortId ?? ""} onAgain={() => setLink(undefined)} />;

  return (
    <form onSubmit={onSubmit} className="flex flex-col gap-4">
      <div className="flex flex-col border-3 sm:flex-row">
        <input name="longUrl" aria-label="Long link" placeholder="Paste a long link" autoComplete="off" inputMode="url" required
          className="h-16 w-full min-w-0 bg-background px-5 text-lg placeholder:text-muted-foreground sm:h-20 sm:text-2xl" />
        <Button type="submit" variant="signal" disabled={busy} className="h-16 shrink-0 border-0 border-t-3 px-8 text-lg sm:h-20 sm:border-t-0 sm:border-l-3 sm:px-12 sm:text-2xl">
          {busy ? "Checking…" : "Shorten"}
        </Button>
      </div>
      <FormError>{error}</FormError>
      <details>
        <summary className="inline-block cursor-pointer py-2 underline underline-offset-4">Add a name, end date or password</summary>
        <div className="grid gap-5 py-4 sm:grid-cols-3">
          <Field label="Name" name="customAlias" hint="3–20 letters, numbers or hyphens" minLength={3} maxLength={20} placeholder="my-link" autoComplete="off" />
          <Field label="Stops working after" name="expiryDays" hint="In days, up to 365" type="number" min={1} max={365} />
          <PasswordField label="Password" name="password" hint="People need it to open the link" minLength={4} maxLength={20} autoComplete="off" />
        </div>
      </details>
    </form>
  );
}

function Result({ shortUrl, shortId, onAgain }: { shortUrl: string; shortId: string; onAgain: () => void }) {
  const [copied, setCopied] = useState(false);
  return (
    <div role="status" className="flex flex-col gap-6 border-3 p-5 sm:flex-row sm:items-center sm:justify-between sm:p-8">
      <div className="flex min-w-0 flex-col items-start gap-4">
        <p className="text-lg">Your short link is ready.</p>
        <a href={shortUrl} className="font-mono text-2xl font-semibold break-all underline underline-offset-8 sm:text-4xl">
          {shortUrl.replace(/^https?:\/\//, "")}
        </a>
        <div className="flex flex-wrap gap-3">
          <Button variant="signal" onClick={() => navigator.clipboard.writeText(shortUrl).then(() => setCopied(true))}>
            {copied ? "Copied" : "Copy link"}
          </Button>
          <Button variant="outline" onClick={onAgain}>Shorten another</Button>
        </div>
      </div>
      {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API for this link; nothing to optimise */}
      <img src={`${API_URL}/api/v1/url/qr/${shortId}?size=300`} alt="QR code for your short link" width={160} height={160} className="shrink-0 border-2" />
    </div>
  );
}
