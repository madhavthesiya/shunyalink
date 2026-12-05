"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ConfirmEmail } from "@/components/dashboard/confirm-email";
import { AppFrame, MENU, menuItem } from "@/components/links/app-frame";
import { ThemeToggle } from "@/components/theme-toggle";
import { Button } from "@/components/ui/button";
import { Toaster } from "@/components/ui/sonner";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
import { useProfile } from "@/hooks/use-links";
import { useLogOut } from "@/hooks/use-log-out";
import { getToken } from "@/lib/session";

export default function DashboardLayout({ children }: { children: React.ReactNode }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { staleTime: 10_000, retry: 1 } } }));
  const router = useRouter();
  const loggedIn = useIsLoggedIn();

  useEffect(() => {
    if (getToken() === null) router.replace("/login"); // not `loggedIn`: that is still false while the page wakes up
  }, [loggedIn, router]);

  return (
    <QueryClientProvider client={client}>
      {loggedIn ? <Frame>{children}</Frame> : null}
      <Toaster position="bottom-center" />
    </QueryClientProvider>
  );
}

function Frame({ children }: { children: React.ReactNode }) {
  const path = usePathname();
  const logOut = useLogOut();
  const { data: profile } = useProfile();

  return (
    <AppFrame className="min-h-dvh"
      menu={MENU.map(({ name, href }) => <Link key={name} href={href} aria-current={path === href || (name === "Links" && path.startsWith("/dashboard/insights")) ? "page" : undefined} className={menuItem}>{name}</Link>)}
      end={<><ThemeToggle />{/* a phone's menu has no room for it; the account page has it too */}<Button variant="ghost" className="hidden px-2 @5xl:inline-flex" onClick={logOut}>Log out</Button></>}>
      <main className="flex h-full flex-col">
        {profile?.emailVerified === false && <ConfirmEmail email={profile.email} />}
        {children}
      </main>
    </AppFrame>
  );
}
