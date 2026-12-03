"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useState } from "react";
import { AuthPage } from "@/components/auth-page";
import { FormError, PasswordField } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";

function ResetForm() {
  const token = useSearchParams().get("token");
  const [done, setDone] = useState(false);
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    await api("/api/v1/auth/reset-password", { method: "POST", json: { token, newPassword: form.get("password") } });
    setDone(true);
  });

  if (done) {
    return (
      <div role="status" className="flex flex-col items-start gap-5">
        <p className="text-lg">Your new password is set.</p>
        <Button asChild size="lg"><Link href="/login">Log in</Link></Button>
      </div>
    );
  }
  if (!token) {
    return (
      <div className="flex flex-col items-start gap-5">
        <p className="text-lg">This link is incomplete. Ask for a new one, and open it from the email.</p>
        <Button asChild size="lg"><Link href="/forgot-password">Get a new link</Link></Button>
      </div>
    );
  }
  return (
    <>
      <FormError>{error}</FormError>
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <PasswordField label="New password" name="password" autoComplete="new-password" hint="At least 8 characters" minLength={8} maxLength={72} required />
        <Button type="submit" variant="signal" size="lg" disabled={busy}>{busy ? "Saving…" : "Save password"}</Button>
      </form>
    </>
  );
}

export default function ResetPasswordPage() {
  return <AuthPage title="Set a new password"><Suspense><ResetForm /></Suspense></AuthPage>;
}
