import { useSyncExternalStore } from "react";

const subscribe = (onChange: () => void) => {
  window.addEventListener("storage", onChange); // logging in or out in another tab
  return () => window.removeEventListener("storage", onChange);
};

/** False while rendering on the server, so the first client render always matches it. */
export function useIsLoggedIn() {
  return useSyncExternalStore(
    subscribe,
    () => localStorage.getItem("authToken") !== null,
    () => false,
  );
}
