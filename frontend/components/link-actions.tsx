"use client";

import { Check, Download, ExternalLink, Share2 } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { copy } from "@/components/copy-button";
import { Button } from "@/components/ui/button";
import { download } from "@/lib/download";

type Props = Omit<React.ComponentProps<typeof Button>, "onClick" | "children">;

/**
 * The things anyone does with a short link once it exists, the same everywhere a link is shown: the dashboard, the
 * dialog that made it, and the home page. Copy has its own button (CopyButton): it is the first thing people do.
 */

/** The phone's share sheet where there is one; on a computer the address is copied, and the button says so. */
export function ShareButton({ url, title, ...props }: Props & { url: string; title?: string }) {
  const [copied, setCopied] = useState(false);
  const onClick = async () => {
    if (navigator.share) {
      await navigator.share({ title, url }).catch(() => undefined); // closing the sheet is not an error
      return;
    }
    if (!(await copy(url))) return;
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };
  return (
    <Button type="button" variant="outline" onClick={onClick} {...props}>
      {copied ? <Check aria-hidden /> : <Share2 aria-hidden />}
      {copied ? "Copied" : "Share"}
    </Button>
  );
}

/** The link's QR code as a PNG, big enough to print (1000 px). */
export function DownloadQrButton({ shortId, ...props }: Props & { shortId: string }) {
  const [busy, setBusy] = useState(false);
  const onClick = async () => {
    setBusy(true);
    await download(`/api/v1/url/qr/${shortId}?size=1000`, `qr-${shortId}.png`).catch((error: Error) => toast.error(`Not downloaded. ${error.message}`));
    setBusy(false);
  };
  return (
    <Button type="button" variant="outline" disabled={busy} onClick={onClick} {...props}>
      <Download aria-hidden />
      Download QR
    </Button>
  );
}

/** Opens the short link in a new tab, as a visitor would: through the check, the password, everything. */
export function OpenButton({ url, ...props }: Props & { url: string }) {
  return (
    <Button asChild variant="outline" {...props}>
      <a href={url} target="_blank" rel="noopener"><ExternalLink aria-hidden />Open<span className="sr-only"> in a new tab</span></a>
    </Button>
  );
}
