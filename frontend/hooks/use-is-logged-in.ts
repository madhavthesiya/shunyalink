import { useRouter } from "next/navigation";
import { useEffect, useSyncExternalStore } from "react";
import { getToken } from "@/lib/session";

const subscribe = (onChange: () => void) => {
  window.addEventListener("storage", onChange); // logging in or out in another tab
  return () => window.removeEventListener("storage", onChange);
};

/** False while rendering on the server, so the first client render always matches it. */
export function useIsLoggedIn() {
  return useSyncExternalStore(
    subscribe,
    () => getToken() !== null,
    () => false,
  );
}

/** For pages that only make sense to someone who isn't logged in. */
export function useSkipIfLoggedIn() {
  const router = useRouter();
  useEffect(() => {
    if (getToken() !== null) router.replace("/dashboard");
  }, [router]);
}
