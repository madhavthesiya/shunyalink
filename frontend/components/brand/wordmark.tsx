import Link from "next/link";
import { Mark } from "@/components/brand/mark";
import { cn } from "@/lib/utils";

export function Wordmark({ className }: { className?: string }) {
  return (
    <Link href="/" className={cn("flex items-center gap-2 text-lg leading-none font-bold tracking-tight sm:text-[1.35rem]", className)}>
      <Mark className="size-8 shrink-0 sm:size-9" />
      ShunyaLink
    </Link>
  );
}
