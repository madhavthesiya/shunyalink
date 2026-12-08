import { useRouter } from "next/navigation";
import { endSession } from "@/lib/session";

export function useLogOut() {
  const router = useRouter();
  return async () => {
    await endSession(); // logged out here even if the server can't be reached
    router.push("/login");
  };
}
