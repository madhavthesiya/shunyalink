"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ConfirmEmail } from "@/components/dashboard/confirm-email";
import { AppFrame, MENU, OPERATOR_MENU, menuItem } from "@/components/links/app-frame";
import { ThemeToggle } from "@/components/theme-toggle";
import { Button } from "@/components/ui/button";
import { Toaster } from "@/components/ui/sonner";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
import { useProfile } from "@/hooks/use-links";
import { useLogOut } from "@/hooks/use-log-out";
import { FEEDBACK_URL } from "@/lib/feedback";
import { isSignedIn } from "@/lib/session";

export default function DashboardLayout({ children }: { children: React.ReactNode }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { staleTime: 10_000, retry: 1 } } }));
  const router = useRouter();
  const loggedIn = useIsLoggedIn();

  useEffect(() => {
    if (!isSignedIn()) router.replace("/login"); // not `loggedIn`: that is still false while the page wakes up
  }, [loggedIn, router]);

  return (
    <QueryClientProvider client={client}>
      {loggedIn ? <Frame>{children}</Frame> : null}
      <Toaster position="bottom-center" />
    </QueryClientProvider>
  );
}

/** What the browser tab says, so several dashboard tabs can be told apart. */
function tabTitle(path: string): string {
  const page = path.startsWith("/dashboard/insights") ? "Insights"
    : [...MENU, ...OPERATOR_MENU].find(({ href }) => href === path)?.name;
  return page ? `${page} | ShunyaLink` : "ShunyaLink";
}

function Frame({ children }: { children: React.ReactNode }) {
  const path = usePathname();
  const logOut = useLogOut();
  const { data: profile } = useProfile();
  const menu = profile?.operator ? [...MENU, ...OPERATOR_MENU] : MENU;

  useEffect(() => {
    document.title = tabTitle(path);
  }, [path]);

  // An operator's phone bar scrolls sideways; keep the page you're on in sight
  useEffect(() => {
    document.querySelector("nav[aria-label=Dashboard] [aria-current=page]")?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [path, menu.length]);

  return (
    <AppFrame className="min-h-dvh"
      menu={menu.map(({ name, href }) => <Link key={name} href={href} aria-current={path === href || (name === "Links" && path.startsWith("/dashboard/insights")) ? "page" : undefined} className={menuItem}>{name}</Link>)}
      end={
        <div className="flex items-center @5xl:w-full @5xl:flex-col @5xl:items-stretch @5xl:gap-1">
          {/* a phone's bar has no room; the account page has it too */}
          <a href={FEEDBACK_URL} className="hidden rounded-md px-2.5 py-2 hover:bg-deep-ink/10 @5xl:block">Send feedback</a>
          {/* Who is logged in, as every app's menu says; a phone's bar has no room, and the account page says it too */}
          {profile && (
            <Link href="/dashboard/account" className="hidden min-w-0 rounded-md px-2.5 py-2 hover:bg-deep-ink/10 @5xl:block">
              <span className="block truncate font-semibold">{profile.name || profile.username}</span>
              <span className="block truncate text-sm opacity-80">{profile.email}</span>
            </Link>
          )}
          <div className="flex items-center">
            <ThemeToggle />
            {/* a phone's menu has no room for it; the account page has it too */}
            <Button variant="ghost" className="hidden px-2 @5xl:inline-flex" onClick={logOut}>Log out</Button>
          </div>
        </div>
      }>
      <main className="flex h-full flex-col">
        {profile?.emailVerified === false && <ConfirmEmail email={profile.email} />}
        {children}
      </main>
    </AppFrame>
  );
}
