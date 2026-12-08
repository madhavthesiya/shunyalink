"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense } from "react";
import { AuthPage } from "@/components/auth-page";
import { Field, FormError, PasswordField } from "@/components/form";
import { GoogleSignIn, OrWithEmail } from "@/components/google-sign-in";
import { Button } from "@/components/ui/button";
import { useSkipIfLoggedIn } from "@/hooks/use-is-logged-in";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";
import { startSession } from "@/lib/session";

function LoginForm() {
  const router = useRouter();
  const params = useSearchParams();
  const verified = params.get("verified"); // set by the link in our confirmation email
  const notice = verified === "true" ? "Your email is confirmed. You can log in now."
    : verified === "false" ? "That email link is too old, or was already used. Log in, and we'll tell you if your email still needs confirming."
    : params.has("expired") ? "You were logged out because it has been a while. Log in to carry on." : "";
  useSkipIfLoggedIn();

  const logIn = async (path: string, json: object) => {
    await api(path, { method: "POST", json }); // the answer sets the session's cookies
    startSession();
    router.push("/dashboard");
  };
  const { busy, error, run, onSubmit } = useSubmit((form) => logIn("/api/v1/auth/login", Object.fromEntries(form)));

  return (
    <>
      {notice && <p role="status" className="rounded-md bg-muted px-4 py-3">{notice}</p>}
      <FormError>{error}</FormError>
      <GoogleSignIn text="signin_with" onToken={(idToken) => run(() => logIn("/api/v1/auth/google", { idToken }))}
        onError={() => run(() => Promise.reject(new Error("Google didn't log you in. Try again.")))} />
      <OrWithEmail />
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Email" name="email" type="email" autoComplete="email" required />
        {/* Where people look for it: beside the field they can't fill in */}
        <div className="relative">
          <PasswordField label="Password" name="password" autoComplete="current-password" required />
          <Link href="/forgot-password" className="absolute top-0 right-0 underline underline-offset-4">Forgot password?</Link>
        </div>
        <Button type="submit" variant="signal" size="lg" disabled={busy}>{busy ? "Logging in…" : "Log in"}</Button>
      </form>
      <p>New here? <Link href="/register" className="font-semibold underline underline-offset-4">Create an account</Link></p>
    </>
  );
}

export default function LoginPage() {
  return <AuthPage title="Log in" pitch><Suspense><LoginForm /></Suspense></AuthPage>;
}
