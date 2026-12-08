"use client";

import Link from "next/link";
import { useTheme } from "next-themes";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { useLogOut } from "@/hooks/use-log-out";
import { FEEDBACK_URL } from "@/lib/feedback";
import { useProfile, useSecurityEmails } from "@/hooks/use-links";

const THEMES = [["light", "Light"], ["dark", "Dark"], ["system", "Same as this device"]] as const;

/** One group of settings: what it is on the left, the controls on the right; stacked on a phone. */
function Section({ title, note, children }: { title: string; note: string; children: React.ReactNode }) {
  return (
    <section aria-labelledby={`${title}-title`} className="grid gap-x-10 gap-y-4 border-t py-7 @2xl:grid-cols-[14rem_minmax(0,1fr)]">
      <div>
        <h2 id={`${title}-title`} className="text-xl font-semibold">{title}</h2>
        <p className="mt-1 text-[0.95rem] text-muted-foreground">{note}</p>
      </div>
      <div className="flex min-w-0 flex-col gap-5">{children}</div>
    </section>
  );
}

export default function AccountPage() {
  const { data: profile, error, refetch } = useProfile();
  const emails = useSecurityEmails();
  const logOut = useLogOut();
  const { theme = "system", setTheme } = useTheme();

  return (
    <div className="w-full max-w-4xl px-4 py-8 sm:px-8">
      <h1 className="display mb-8 text-4xl">Account</h1>
      {profile ? (
        <>
          <Section title="You" note="The address you sign in with, and where we write to you.">
            <div>
              <p className="text-lg font-semibold wrap-anywhere">{profile.email}</p>
              <p className={profile.emailVerified ? "text-safe-ink" : "text-checking-ink"}>{profile.emailVerified ? "Confirmed" : "Not confirmed yet. Look for our email."}</p>
            </div>
          </Section>
          <Section title="Emails" note="Only about your links. Nothing else, ever.">
            <div className="flex items-center justify-between gap-6">
              <div className="min-w-0">
                <p id="blocked-emails" className="font-semibold">Email me when a link is blocked</p>
                <p id="blocked-emails-note" className="text-[0.95rem] text-muted-foreground">Which link, and why. Visitors see a warning instead of the page.</p>
              </div>
              <Switch aria-labelledby="blocked-emails" aria-describedby="blocked-emails-note" checked={profile.securityEmails ?? true} onCheckedChange={(on) => emails.mutate(on)} />
            </div>
          </Section>
        </>
      ) : error ? (
        <div role="alert" className="flex flex-col items-start gap-4 border-t py-7"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button></div>
      ) : <div role="status" aria-label="Loading your account" className="mb-8 h-48 animate-pulse rounded-md bg-muted" />}
      <Section title="Password" note="We email you a link to set a new one.">
        <Link href="/forgot-password" className="self-start py-1 font-semibold underline underline-offset-4">Change your password</Link>
      </Section>
      <Section title="Feedback" note="What confused you, what broke, what you'd change.">
        <a href={FEEDBACK_URL} className="self-start py-1 font-semibold underline underline-offset-4">Send feedback</a>
        <p className="-mt-3 text-[0.95rem] text-muted-foreground">A short Google Form. Your name and email are only included if you type them.</p>
      </Section>
      <Section title="This device" note="Only here: your other devices keep their own.">
        <fieldset>
          <legend className="mb-2 font-semibold">Colours</legend>
          <div className="flex flex-wrap rounded-md bg-muted p-1">
            {THEMES.map(([value, name]) => (
              <button key={value} type="button" aria-pressed={theme === value} onClick={() => setTheme(value)}
                className="h-10 flex-1 rounded-sm px-3.5 whitespace-nowrap aria-pressed:bg-foreground aria-pressed:font-semibold aria-pressed:text-background">{name}</button>
            ))}
          </div>
        </fieldset>
        <Button variant="outline" className="self-start" onClick={logOut}>Log out</Button>
      </Section>
    </div>
  );
}
