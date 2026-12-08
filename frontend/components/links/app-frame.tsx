import Link from "next/link";
import { Mark } from "@/components/brand/mark";
import { cn } from "@/lib/utils";

export const MENU = [
  { name: "Links", href: "/dashboard" },
  { name: "Bio page", href: "/dashboard/bio" },
  { name: "Account", href: "/dashboard/account" },
];
/** Only in an operator's menu (ADR 0050): everyone else's menu, and the server, act as if it doesn't exist. */
export const OPERATOR_MENU = [{ name: "Review", href: "/dashboard/review" }, { name: "Usage", href: "/dashboard/usage" }];
export const menuItem = "rounded-md px-1.5 py-2 @sm:px-3 whitespace-nowrap aria-[current=page]:bg-deep-ink/15 aria-[current=page]:font-semibold";

/**
 * The dashboard's green menu and the space beside it. On a narrow screen the menu is a bar on top; an operator's has more
 * items than a phone has room for, so that bar scrolls sideways on its own and the page never does.
 */
export function AppFrame({ menu, end, className, children }: { menu: React.ReactNode; end?: React.ReactNode; className?: string; children: React.ReactNode }) {
  return (
    <div className={cn("surface @container", className)}>
      <div className="grid min-h-[inherit] grid-cols-[minmax(0,1fr)] grid-rows-[auto_1fr] @5xl:grid-cols-[10.5rem_minmax(0,1fr)] @5xl:grid-rows-1">
        <div className="deep">
          <nav aria-label="Dashboard" className="flex h-full max-h-dvh items-center overflow-x-auto px-1.5 @sm:gap-1 @sm:px-2.5 py-2 @5xl:sticky @5xl:top-0 @5xl:flex-col @5xl:items-stretch @5xl:gap-0.5 @5xl:overflow-visible @5xl:py-5">
            {/* The logo goes to the home page, as on every other page and in most apps */}
            <Link href="/" aria-label="ShunyaLink home" className="mx-0.5 shrink-0 rounded-md p-1 @sm:mx-1 @5xl:mx-1.5 @5xl:mb-3 @5xl:self-start">
              <Mark className="size-7 @5xl:size-8" />
            </Link>
            {menu}
            {end && <div className="ml-auto flex @5xl:mt-auto @5xl:ml-0">{end}</div>}
          </nav>
        </div>
        <div className="min-w-0">{children}</div>
      </div>
    </div>
  );
}
