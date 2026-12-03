"use client";

import Link from "next/link";
import { Button } from "@/components/ui/button";
import { Switch } from "@/components/ui/switch";
import { useLogOut } from "@/hooks/use-log-out";
import { useProfile, useSecurityEmails } from "@/hooks/use-links";

const row = "flex flex-wrap items-center justify-between gap-x-8 gap-y-3 border-t py-5";

export default function AccountPage() {
  const { data: profile, error, refetch } = useProfile();
  const emails = useSecurityEmails();
  const logOut = useLogOut();
  return (
    <div className="w-full max-w-2xl px-4 py-8 sm:px-8">
      <h1 className="display mb-8 text-4xl">Account</h1>
      {profile ? (
        <>
          <div className={row}><span>Email</span><span className="font-semibold wrap-anywhere">{profile.email}</span></div>
          <label className={row}>
            <span className="min-w-0 flex-1">Email me when a link is blocked</span>
            <Switch checked={profile.securityEmails ?? true} onCheckedChange={(on) => emails.mutate(on)} />
          </label>
        </>
      ) : error ? (
        <div role="alert" className="flex flex-col items-start gap-4 pb-8"><p>{error.message}</p><Button variant="outline" onClick={() => refetch()}>Load it again</Button></div>
      ) : <div role="status" aria-label="Loading your account" className="mb-8 h-32 animate-pulse rounded-md bg-muted" />}
      <div className={row}><span>Password</span><Link href="/forgot-password" className="py-1 font-semibold underline underline-offset-4">Change it</Link></div>
      <div className={`${row} border-b`}><span>This device</span><Button variant="outline" onClick={logOut}>Log out</Button></div>
    </div>
  );
}
