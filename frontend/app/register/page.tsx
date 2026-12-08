"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { AuthPage } from "@/components/auth-page";
import { Field, FormError, PasswordField } from "@/components/form";
import { GoogleSignIn, OrWithEmail } from "@/components/google-sign-in";
import { Button } from "@/components/ui/button";
import { useSkipIfLoggedIn } from "@/hooks/use-is-logged-in";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";
import { startSession } from "@/lib/session";

export default function RegisterPage() {
  const router = useRouter();
  useSkipIfLoggedIn();
  const signUp = async (path: string, json: object) => {
    await api(path, { method: "POST", json }); // the answer sets the session's cookies
    startSession();
    router.push("/dashboard");
  };
  const { busy, error, run, onSubmit } = useSubmit((form) => signUp("/api/v1/auth/register", Object.fromEntries(form)));

  return (
    <AuthPage title="Create your account" pitch>
      <FormError>{error}</FormError>
      <GoogleSignIn text="signup_with" onToken={(idToken) => run(() => signUp("/api/v1/auth/google", { idToken }))}
        onError={() => run(() => Promise.reject(new Error("Google didn't sign you up. Try again.")))} />
      <OrWithEmail />
      <form onSubmit={onSubmit} className="flex flex-col gap-5">
        <Field label="Name" name="name" autoComplete="name" required />
        <Field label="Email" name="email" type="email" autoComplete="email" required />
        <PasswordField label="Password" name="password" autoComplete="new-password" hint="At least 8 characters" minLength={8} maxLength={72} required />
        <Button type="submit" variant="signal" size="lg" disabled={busy}>{busy ? "Creating your account…" : "Create account"}</Button>
        <p className="text-sm text-muted-foreground">
          By creating an account, you agree to the <Link href="/terms" className="underline underline-offset-4">terms</Link> and
          the <Link href="/privacy" className="underline underline-offset-4">privacy policy</Link>.
        </p>
      </form>
      <p>Already have an account? <Link href="/login" className="font-semibold underline underline-offset-4">Log in</Link></p>
    </AuthPage>
  );
}
