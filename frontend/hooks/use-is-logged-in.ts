import { useRouter } from "next/navigation";
import { useEffect, useSyncExternalStore } from "react";
import { forgetOldSession, isSignedIn } from "@/lib/session";

// Cookies announce no changes everywhere, so: whenever the person comes back to this tab, maybe from logging out in another
const subscribe = (onChange: () => void) => {
  forgetOldSession(); // this hook runs on nearly every page: an old token in storage goes on the first visit
  window.addEventListener("focus", onChange);
  document.addEventListener("visibilitychange", onChange);
  return () => {
    window.removeEventListener("focus", onChange);
    document.removeEventListener("visibilitychange", onChange);
  };
};

/** False while rendering on the server, so the first client render always matches it. */
export function useIsLoggedIn() {
  return useSyncExternalStore(
    subscribe,
    isSignedIn,
    () => false,
  );
}

/** For pages that only make sense to someone who isn't logged in. */
export function useSkipIfLoggedIn() {
  const router = useRouter();
  useEffect(() => {
    if (isSignedIn()) router.replace("/dashboard");
  }, [router]);
}
