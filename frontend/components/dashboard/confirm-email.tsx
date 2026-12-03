"use client";

import { toast } from "sonner";
import { useSubmit } from "@/hooks/use-submit";
import { api } from "@/lib/api";

/** Until the email is confirmed, the backend refuses new links. */
export function ConfirmEmail({ email }: { email?: string }) {
  const { busy, error, run } = useSubmit();
  return (
    <div className="flex flex-wrap items-center gap-x-5 gap-y-1 bg-checking-wash px-4 py-3 text-checking-ink">
      <p>{error || <><b>Confirm your email to make links.</b> We sent a message to {email}.</>}</p>
      <button type="button" disabled={busy} className="py-1 font-semibold underline underline-offset-4"
        onClick={() => run(async () => {
          await api("/api/v1/auth/resend-verification", { method: "POST", json: { email } });
          toast("Sent again. If you don't see it, look in spam.");
        })}>
        {busy ? "Sending…" : "Send it again"}
      </button>
    </div>
  );
}
