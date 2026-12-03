"use client";

import Link from "next/link";
import { Wordmark } from "@/components/brand/wordmark";
import { ThemeToggle } from "@/components/theme-toggle";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";

const navLink = "inline-flex h-11 items-center whitespace-nowrap font-mono text-[13px] sm:text-sm underline-offset-4 decoration-2 hover:underline";

export function Header() {
  const isLoggedIn = useIsLoggedIn();

  return (
    <header className="border-b-3 bg-background">
      <div className="mx-auto flex min-h-16 max-w-6xl items-center justify-between gap-3 px-4 sm:px-6">
        <Wordmark />
        <nav aria-label="Main" className="flex items-center gap-2.5 sm:gap-6">
          {isLoggedIn ? (
            <Link href="/dashboard" className={navLink}>Dashboard</Link>
          ) : (
            <>
              <Link href="/login" className={navLink}>Log in</Link>
              <Link href="/register" className={`${navLink} underline`}>Sign up</Link>
            </>
          )}
          <ThemeToggle />
        </nav>
      </div>
    </header>
  );
}
