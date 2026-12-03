"use client";

import Link from "next/link";
import { Wordmark } from "@/components/brand/wordmark";
import { ThemeToggle } from "@/components/theme-toggle";
import { Button } from "@/components/ui/button";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";
import { cn } from "@/lib/utils";

const navLink = "inline-flex h-11 items-center whitespace-nowrap underline-offset-4 hover:underline";

/** `sections` are links to parts of the page it's on. `className` fits it to a coloured background. */
export function Header({ sections = [], className }: { sections?: [name: string, href: string][]; className?: string }) {
  const isLoggedIn = useIsLoggedIn();

  return (
    <header className={cn("relative border-b bg-background", className)}>
      <div className="mx-auto flex min-h-18 max-w-7xl items-center gap-3 px-4 sm:gap-6 sm:px-8">
        <Wordmark className="mr-auto lg:mr-3" />
        <nav aria-label="Main" className="flex items-center gap-2 sm:gap-5 lg:flex-1">
          {sections.map(([name, href]) => <a key={href} href={href} className={cn(navLink, "hidden lg:inline-flex")}>{name}</a>)}
          <span className="hidden flex-1 lg:block" />
          <ThemeToggle />
          {isLoggedIn ? (
            <Link href="/dashboard" className={navLink}>Dashboard</Link>
          ) : (
            <>
              <Link href="/login" className={navLink}>Log in</Link>
              <Button asChild className="hidden sm:inline-flex"><Link href="/register">Sign up</Link></Button>
            </>
          )}
        </nav>
      </div>
    </header>
  );
}
