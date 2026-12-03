"use client";

import { Button } from "@/components/ui/button";
import { Dialog } from "@/components/ui/dialog";
import { useSubmit } from "@/hooks/use-submit";
import { FormError } from "@/components/form";
import { download } from "@/lib/download";
import { API_URL } from "@/lib/site";

export function QrCode({ shortId, onClose }: { shortId: string; onClose: () => void }) {
  const { busy, error, run } = useSubmit();
  return (
    <Dialog title="QR code" onClose={onClose}>
      <div className="flex flex-col items-start gap-5">
        {/* eslint-disable-next-line @next/next/no-img-element -- drawn by the API for this link; nothing to optimise */}
        <img src={`${API_URL}/api/v1/url/qr/${shortId}?size=300`} alt={`QR code that opens /${shortId}`} width={300} height={300} className="rounded-md border bg-white" />
        <FormError>{error}</FormError>
        <Button disabled={busy} onClick={() => run(() => download(`/api/v1/url/qr/${shortId}?size=1000`, `qr-${shortId}.png`))}>Download</Button>
      </div>
    </Dialog>
  );
}
