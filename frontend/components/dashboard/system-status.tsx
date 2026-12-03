"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";

/** One line on the owner's dashboard. Visitors of public pages don't need the backend's health, so nothing polls there. */
export function SystemStatus() {
  const [up, setUp] = useState<boolean | null>(null);

  useEffect(() => {
    const check = () =>
      api("/actuator/health", { cache: "no-store" }).then(() => setUp(true), () => setUp(false));
    check();
    const timer = setInterval(check, 60_000);
    return () => clearInterval(timer);
  }, []);

  return (
    <p role="status" className="mx-auto max-w-6xl px-4 py-8 text-sm text-muted-foreground sm:px-6">
      {up === null ? "Checking the service…" : up ? "The service is running." : "The service isn't responding. Your links may be slow to update."}
    </p>
  );
}
