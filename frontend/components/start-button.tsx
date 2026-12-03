"use client";

import Link from "next/link";
import { Button } from "@/components/ui/button";
import { useIsLoggedIn } from "@/hooks/use-is-logged-in";

/** The home page's main button. Someone who has an account already gets their dashboard. */
export function StartButton({ className }: { className?: string }) {
  const isLoggedIn = useIsLoggedIn();
  return <Button asChild variant="signal" size="lg" className={className}><Link href={isLoggedIn ? "/dashboard" : "/register"}>{isLoggedIn ? "Open your dashboard" : "Get started"}</Link></Button>;
}
