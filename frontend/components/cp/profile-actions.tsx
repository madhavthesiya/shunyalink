"use client";

import { Check, Copy, Share2 } from "lucide-react";
import { useState } from "react";
import { copy } from "@/components/copy-button";

/**
 * The two things a visitor does with a good profile: keep its address, or send it on. They sit on the person's own
 * colour, so they take the text colour from it rather than the theme.
 */
export function ProfileActions({ url, title }: { url: string; title: string }) {
  const [copied, setCopied] = useState(false);
  const copyLink = async () => {
    if (!(await copy(url))) return;
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };
  const share = async () => {
    if (navigator.share) await navigator.share({ title, url }).catch(() => undefined); // closing the sheet is not an error
    else await copyLink();
  };
  const button = "inline-flex h-10 items-center gap-2 rounded-lg px-3.5 font-semibold [&>svg]:size-4";
  return (
    <div className="flex gap-2">
      <button type="button" onClick={copyLink} className={`${button} border border-current/40`}>
        {copied ? <Check aria-hidden /> : <Copy aria-hidden />}
        <span>{copied ? "Copied" : <>Copy <span className="max-sm:sr-only">profile </span>link</>}</span>
      </button>
      <button type="button" onClick={share} className={`${button} bg-(--signal) text-(--signal-ink)`}>
        <Share2 aria-hidden />
        Share
      </button>
    </div>
  );
}
