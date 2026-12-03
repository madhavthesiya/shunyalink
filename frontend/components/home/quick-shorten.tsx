"use client";

import Link from "next/link";
import { useState } from "react";
import { copy, CopyButton } from "@/components/copy-button";
import { Field, FormError, PasswordField } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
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
    <form onSubmit={onSubmit} className="flex max-w-2xl flex-col gap-3">
      <div className="flex flex-col gap-2 sm:flex-row">
        <input name="longUrl" aria-label="Long link" placeholder="Paste a long link" autoComplete="off" inputMode="url" required
          className="h-14 w-full min-w-0 rounded-md border-[1.5px] border-peach-ink bg-white px-4 text-lg text-peach-ink placeholder:text-peach-ink/75" />
        <Button type="submit" variant="signal" disabled={busy} className="h-14 shrink-0 px-7 text-lg">
          {busy ? "Checking…" : "Shorten"}
        </Button>
      </div>
      <FormError>{error}</FormError>
      <details>
        <summary className="inline-block cursor-pointer py-2 underline underline-offset-4">Add a name, end date or password</summary>
        <div className="surface mt-2 grid gap-5 rounded-xl p-5 sm:grid-cols-3">
          <Field label="Name" name="customAlias" hint="3–20 letters, numbers or hyphens" minLength={3} maxLength={20} placeholder="my-link" autoComplete="off" />
          <Field label="Stops working after" name="expiryDays" hint="In days, up to 365" type="number" min={1} max={365} />
          <PasswordField label="Password" name="password" hint="People need it to open the link" minLength={4} maxLength={20} autoComplete="off" />
        </div>
      </details>
    </form>
  );
}

const inline = "font-semibold underline underline-offset-4";

function Result({ shortUrl, shortId, onAgain }: { shortUrl: string; shortId: string; onAgain: () => void }) {
  const isLoggedIn = useIsLoggedIn();
  return (
    <div role="status" className="surface flex max-w-2xl flex-col gap-6 rounded-xl p-5 sm:flex-row sm:items-center sm:justify-between sm:p-7">
      <div className="flex min-w-0 flex-col items-start gap-4">
        <p className="text-lg">Your short link is ready.</p>
        <a href={shortUrl} className="text-2xl font-semibold break-all underline underline-offset-6 sm:text-3xl">
          {shortUrl.replace(/^https?:\/\//, "")}
        </a>
        <div className="flex flex-wrap gap-3">
          <CopyButton variant="signal" onCopy={() => copy(shortUrl)}>Copy link</CopyButton>
          <Button variant="outline" onClick={onAgain}>Shorten another</Button>
        </div>
        <p>{isLoggedIn ? <>It&apos;s in <Link href="/dashboard" className={inline}>your dashboard</Link>.</> : <><Link href="/register" className={inline}>Sign up</Link> to see clicks on your next links, and to edit or delete them.</>}</p>
      </div>
      {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API for this link; nothing to optimise */}
      <img src={`${API_URL}/api/v1/url/qr/${shortId}?size=300`} alt="QR code for your short link" width={160} height={160} className="shrink-0 rounded-md" />
    </div>
  );
}
