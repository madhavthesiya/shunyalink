"use client";

import { Lock, QrCode, ShieldCheck, Link2 } from "lucide-react";
import Link from "next/link";
import { useState } from "react";
import { copy, CopyButton } from "@/components/copy-button";
import { Field, FormError, PasswordField } from "@/components/form";
import { DownloadQrButton, OpenButton, ShareButton } from "@/components/link-actions";
import { StateBanner } from "@/components/links/link-state";
import { Button } from "@/components/ui/button";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
import { useSubmit } from "@/hooks/use-submit";
import { api, type Schema } from "@/lib/api";
import { linkState } from "@/lib/links";
import { API_URL } from "@/lib/site";

type Made = Schema<"ShortenResponse">;

/**
 * The home page's first job, as on every link shortener people know: paste a link, get a short one. Under the form,
 * where the page used to show a dashboard full of example links, the visitor's own link appears: its address, its QR
 * code and how its first check came out. Before that, the same place says what they will get. No invented links.
 */
export function HeroShortener() {
  const [link, setLink] = useState<Made>();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    const value = (name: string) => form.get(name)?.toString().trim() || undefined;
    const url = value("longUrl") ?? "";
    setLink(await api<Made>("/api/v1/url/shorten", {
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

  return (
    <div>
      <form onSubmit={onSubmit} className="flex max-w-2xl flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row">
          <input name="longUrl" aria-label="Long link" placeholder="Paste a long link to shorten it" autoComplete="off" inputMode="url" required
            className="h-14 w-full min-w-0 rounded-md border-0 bg-white px-4 text-lg text-[#10211b] placeholder:text-[#51635b]" />
          <Button type="submit" variant="signal" disabled={busy} className="h-14 shrink-0 px-8 text-lg">{busy ? "Checking…" : "Shorten"}</Button>
        </div>
        <FormError>{error}</FormError>
        <details className="text-deep-soft">
          <summary className="inline-block cursor-pointer py-2">
            No account needed. <span className="text-deep-ink underline underline-offset-4">Add a name, end date or password</span>
          </summary>
          <div className="surface mt-2 grid gap-5 rounded-xl p-5 text-foreground sm:grid-cols-3">
            <Field label="Name" name="customAlias" hint="3–20 letters, numbers or hyphens" minLength={3} maxLength={20} placeholder="my-link" autoComplete="off" />
            <Field label="Stops working after" name="expiryDays" hint="In days, up to 365" type="number" min={1} max={365} />
            <PasswordField label="Password" name="password" hint="People need it to open the link" minLength={4} maxLength={20} autoComplete="off" />
          </div>
        </details>
      </form>

      <section aria-label={link ? "Your new link" : "What you get"} className="surface mt-10 flex flex-wrap overflow-hidden rounded-xl border text-foreground">
        {link?.shortId ? <Result link={link} onAgain={() => setLink(undefined)} /> : <WhatYouGet />}
      </section>
    </div>
  );
}

const PROMISES = [
  [Link2, "A short address", "To copy, share, or put on your bio page."],
  [QrCode, "A QR code", "Big enough to print on a poster."],
  [ShieldCheck, "A safety check", "The page is checked before the link is made, and every few hours after."],
  [Lock, "An end date and a password", "If you want them. Both are optional."],
] as const;

/** Before a link is made: what making one gives you, in the place where it will appear. */
function WhatYouGet() {
  return (
    <div className="grid w-full gap-x-8 gap-y-5 p-6 sm:grid-cols-2 sm:p-8 lg:grid-cols-4">
      {PROMISES.map(([Icon, name, text]) => (
        <div key={name} className="flex gap-3">
          <Icon aria-hidden className="mt-0.5 size-6 shrink-0 text-safe-ink" />
          <p><span className="block font-semibold">{name}</span><span className="text-muted-foreground">{text}</span></p>
        </div>
      ))}
    </div>
  );
}

function Result({ link, onAgain }: { link: Made; onAgain: () => void }) {
  const isLoggedIn = useIsLoggedIn();
  const shortId = link.shortId ?? "";
  const address = link.shortUrl ?? `${API_URL}/${shortId}`;
  const state = linkState({ securityState: link.securityState });
  return (
    <>
      <div className="flex min-w-0 flex-[3_1_30rem] flex-col gap-4 p-6 sm:p-7">
        <div>
          <h2 className="text-2xl font-semibold">Your link is ready</h2>
          <p className="text-[0.95rem] wrap-anywhere text-muted-foreground">Goes to {link.longUrl?.replace(/^https?:\/\//, "")}</p>
        </div>
        <div className="flex items-center gap-3 rounded-md bg-muted py-1.5 pr-1.5 pl-4">
          <span className="min-w-0 flex-1 truncate text-xl font-semibold">{address.replace(/^https?:\/\//, "")}</span>
          <CopyButton autoFocus className="h-11 px-5" onCopy={() => copy(address)} />
        </div>
        {state && <StateBanner state={state} checkedAt={link.createdAt} />}
        <div className="flex flex-wrap items-center gap-2">
          <ShareButton url={address} title={link.title} className="h-10" />
          <OpenButton url={address} className="h-10" />
          <button type="button" onClick={onAgain} className="px-2 py-2 underline underline-offset-4">Shorten another</button>
        </div>
        <p className="border-t pt-4 text-muted-foreground">
          {isLoggedIn
            ? <>It&apos;s in <Link href="/dashboard" className="font-semibold text-foreground underline underline-offset-4">your dashboard</Link>, with its clicks.</>
            : <><Link href="/register" className="font-semibold text-foreground underline underline-offset-4">Sign up</Link> to see who opens your links, change them, and get an email if one turns dangerous.</>}
        </p>
      </div>
      <div className="flex flex-[1_1_15rem] flex-col items-center justify-center gap-4 bg-peach p-6 text-peach-ink [--focus:var(--peach-ink)]">
        {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API for this link; nothing to optimise */}
        <img src={`${API_URL}/api/v1/url/qr/${shortId}?size=300`} alt={`QR code that opens ${address.replace(/^https?:\/\//, "")}`} width={176} height={176} className="size-44 rounded-lg bg-white p-1.5" />
        <DownloadQrButton shortId={shortId} className="h-10 border-peach-ink bg-transparent text-peach-ink hover:bg-peach-ink/10" />
      </div>
    </>
  );
}
