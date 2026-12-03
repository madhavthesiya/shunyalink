import { useRouter } from "next/navigation";
import { api } from "@/lib/api";
import { endSession } from "@/lib/session";

export function useLogOut() {
  const router = useRouter();
  return async () => {
    await api("/api/v1/auth/logout", { method: "POST", auth: true }).catch(() => {}); // logged out here either way
    endSession();
    router.push("/login");
  };
}
