"use client";

import Link from "next/link";
import { useState } from "react";
import { AuthPage } from "@/components/auth-page";
import { Field, FormError } from "@/components/form";
import { Button } from "@/components/ui/button";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";

export default function ForgotPasswordPage() {
  const [sent, setSent] = useState("");
  const { busy, error, onSubmit } = useSubmit(async (form) => {
    setSent(await api<string>("/api/v1/auth/forgot-password", { method: "POST", json: Object.fromEntries(form) }));
  });

  return (
    <AuthPage title="Forgot your password?">
      <div role="status" className="empty:absolute">{sent && <p className="border-2 px-4 py-3">{sent}</p>}</div>
      <FormError>{error}</FormError>
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Email" name="email" type="email" autoComplete="email" hint="We'll send a link to set a new password." required />
        <Button type="submit" variant="signal" size="lg" disabled={busy}>{busy ? "Sending…" : "Send the link"}</Button>
      </form>
      <Link href="/login" className="self-start underline underline-offset-4">Back to log in</Link>
    </AuthPage>
  );
}
