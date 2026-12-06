"use client";

import { useParams } from "next/navigation";
import { Wordmark } from "@/components/brand/wordmark";
import { FormError, PasswordField } from "@/components/form";
import { ReportThisLink } from "@/components/report-this-link";
import { Button } from "@/components/ui/button";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";

export default function PasswordPage() {
  const { shortId } = useParams<{ shortId: string }>();
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    const { longUrl } = await api<{ longUrl: string }>(`/api/v1/url/resolve/${shortId}`, { method: "POST", json: { password: form.get("password") } });
    window.location.href = longUrl;
  });

  return (
    <div className="flex min-h-screen flex-col">
      <header className="mx-auto w-full max-w-6xl px-4 py-5 sm:px-6"><Wordmark /></header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-8 px-4 pb-24 sm:px-6">
        <h1 className="display max-w-[12em] text-5xl sm:text-7xl">This link needs a password</h1>
        <p className="text-lg">The person who shared it with you has the password.</p>
        <form onSubmit={onSubmit} className="flex max-w-md flex-col gap-5">
          <PasswordField label="Password" name="password" autoComplete="off" autoFocus required />
          <FormError>{error}</FormError>
          <Button type="submit" variant="signal" size="lg" disabled={busy}>{busy ? "Opening…" : "Open the link"}</Button>
        </form>
        <p className="text-muted-foreground">/{shortId}</p>
        <ReportThisLink shortId={shortId} />
      </main>
    </div>
  );
}
