import Link from "next/link";
import { Mark } from "@/components/brand/mark";
import { cn } from "@/lib/utils";

export function Wordmark({ className }: { className?: string }) {
  return (
    <Link href="/" className={cn("wordmark flex items-center gap-2 text-sm leading-none sm:gap-2.5 sm:text-xl", className)}>
      <Mark className="size-7 shrink-0 sm:size-9" />
      SHUNYALINK
    </Link>
  );
}
