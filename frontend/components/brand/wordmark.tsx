import Link from "next/link";
import { cn } from "@/lib/utils";

export function Wordmark({ className }: { className?: string }) {
  return (
    <Link href="/" className={cn("wordmark text-base sm:text-xl leading-none", className)}>
      SHUNYALINK
    </Link>
  );
}
