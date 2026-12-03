"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { LogOut } from "lucide-react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ConfirmEmail } from "@/components/dashboard/confirm-email";
import { AppFrame, MENU, menuItem } from "@/components/links/app-frame";
import { ThemeToggle } from "@/components/theme-toggle";
import { Button } from "@/components/ui/button";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
import { useProfile } from "@/hooks/use-links";
import { api } from "@/lib/api";
import { endSession, getToken } from "@/lib/session";

export default function DashboardLayout({ children }: { children: React.ReactNode }) {
  const [client] = useState(() => new QueryClient({ defaultOptions: { queries: { staleTime: 10_000, retry: 1 } } }));
  const router = useRouter();
  const loggedIn = useIsLoggedIn();

  useEffect(() => {
    if (getToken() === null) router.replace("/login"); // not `loggedIn`: that is still false while the page wakes up
  }, [loggedIn, router]);

  return <QueryClientProvider client={client}>{loggedIn ? <Frame>{children}</Frame> : null}</QueryClientProvider>;
}

function Frame({ children }: { children: React.ReactNode }) {
  const path = usePathname();
  const router = useRouter();
  const { data: profile } = useProfile();

  const logOut = async () => {
    await api("/api/v1/auth/logout", { method: "POST", auth: true }).catch(() => {}); // logged out here either way
    endSession();
    router.push("/login");
  };

  return (
    <AppFrame className="min-h-dvh"
      menu={MENU.map(({ name, href }) => <Link key={name} href={href} aria-current={path === href || (name === "Links" && path.startsWith("/dashboard/insights")) ? "page" : undefined} className={menuItem}>{name}</Link>)}
      end={<><ThemeToggle /><Button variant="ghost" className="px-3.5 @5xl:px-2" onClick={logOut}><LogOut aria-hidden className="@5xl:hidden" /><span className="sr-only @5xl:not-sr-only">Log out</span></Button></>}>
      <main className="flex h-full flex-col">
        {profile?.emailVerified === false && <ConfirmEmail email={profile.email} />}
        {children}
      </main>
    </AppFrame>
  );
}
