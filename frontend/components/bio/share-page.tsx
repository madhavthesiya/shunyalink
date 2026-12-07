"use client";

import { Check, Share2 } from "lucide-react";
import { useState } from "react";
import { copy } from "@/components/copy-button";

/** Shares the page: a phone's own share sheet where there is one, otherwise the address is copied. */
export function SharePage({ url, title }: { url: string; title: string }) {
  const [copied, setCopied] = useState(false);
  const onClick = async () => {
    if (navigator.share) {
      // A person closing the sheet is not an error
      await navigator.share({ title, url }).catch(() => undefined);
      return;
    }
    if (!(await copy(url))) return;
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };
  return (
    <button type="button" onClick={onClick} aria-label={copied ? "Address copied" : "Share this page"}
      className="grid size-11 place-items-center rounded-full bg-current/15 [&>svg]:size-5">
      {copied ? <Check aria-hidden /> : <Share2 aria-hidden />}
    </button>
  );
}
