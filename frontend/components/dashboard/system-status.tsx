"use client";

import { useEffect, useState } from "react";
import { API_URL } from "@/lib/site";

/** One line on the owner's dashboard. Visitors of public pages don't need the backend's health, so nothing polls there. */
export function SystemStatus() {
  const [up, setUp] = useState<boolean | null>(null);

  useEffect(() => {
    const check = () =>
      fetch(`${API_URL}/actuator/health`, { cache: "no-store" })
        .then((res) => setUp(res.ok))
        .catch(() => setUp(false));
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
