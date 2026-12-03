"use client";

import { Check, Copy } from "lucide-react";
import { useState } from "react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";

export const copy = (text: string) =>
  navigator.clipboard.writeText(text).then(() => true, () => { toast.error("Your browser didn't allow copying."); return false; });

type Props = Omit<React.ComponentProps<typeof Button>, "onCopy"> & { onCopy: () => Promise<boolean> | void; name?: string };

/** Says "Copied" where the person is looking. With `name` it is a small icon for that thing. */
export function CopyButton({ onCopy, name, children = "Copy", ...props }: Props) {
  const [copied, setCopied] = useState(false);
  const onClick = async () => {
    if (!(await onCopy())) return;
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };
  return (
    <Button type="button" onClick={onClick} {...props} {...(name && { size: "icon", variant: "ghost", "aria-label": copied ? "Copied" : `Copy ${name}` })}>
      {name ? (copied ? <Check aria-hidden /> : <Copy aria-hidden />) : copied ? "Copied" : children}
    </Button>
  );
}
